package commerce.gateway;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.ArrayList;
import java.sql.SQLException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@RestController
public class CatalogSearch {
    private final JdbcClient db;

    CatalogSearch(JdbcClient db) {
        this.db = db;
    }

    record Filters(@Size(max=80) String category, @NotNull @Size(max=200) String query,
                   @NotNull @Pattern(regexp="LKR") String currency, @PositiveOrZero Long maxPriceMinor,
                   @Pattern(regexp="lt|lte") String priceComparator,
                   @NotNull @Size(max=8) List<@NotBlank @Size(max=64) String> preferredAttributes) {}
    record Money(long amountMinor, String currency) {}
    record Evidence(String id, String attribute, String value) {}
    private static final ObjectMapper JSON = new ObjectMapper();
    record Candidate(UUID productId, UUID variantId, String title, String merchantUrl,
                     Money price, Instant sourceUpdatedAt, List<Evidence> evidence) {}
    record Results(List<Candidate> candidates) {}

    @PostMapping("/v1/products/search")
    @Transactional(readOnly = true, timeout = 5)
    public Results search(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody Filters filters) {
        if ((filters.maxPriceMinor() == null) != (filters.priceComparator() == null)) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, "Budget requires a comparator and amount");
        }
        UUID tenant = verifiedTenant(jwt);
        db.sql("select set_config('commerce.tenant_id', ?, true)").param(tenant.toString())
                .query(String.class).single();

        var candidates = db.sql("""
                select p.id as product_id, v.id as variant_id, p.title, p.merchant_url,
                       v.price_minor, v.currency, v.source_updated_at, v.attributes
                from commerce.product p
                join commerce.variant v on (v.tenant_id, v.product_id) = (p.tenant_id, p.id)
                join commerce.inventory i on (i.tenant_id, i.variant_id) = (v.tenant_id, v.id)
                where p.tenant_id = :tenant and p.published and i.on_hand > i.reserved
                  and v.valid_until > statement_timestamp()
                  and v.currency = :currency and (cast(:category as text) is null or p.category = :category)
                  and (cast(:budget as bigint) is null or v.price_minor < :budget
                       or (:comparison = 'lte' and v.price_minor = :budget))
                  and (:query = '' or to_tsvector('simple', p.title || ' ' || p.category || ' ' || v.attributes::text)
                       @@ plainto_tsquery('simple', :query))
                order by (select count(*) from unnest(string_to_array(:preferences, chr(31))) pref
                          where strpos(lower(v.attributes::text), lower(pref)) > 0) desc,
                         v.price_minor, v.id
                limit 12
                """).param("tenant", tenant).param("category", filters.category())
                .param("budget", filters.maxPriceMinor()).param("comparison", filters.priceComparator())
                .param("query", filters.query().strip()).param("currency", filters.currency())
                .param("preferences", String.join("\u001f", filters.preferredAttributes()))
                .query((row, index) -> new Candidate(row.getObject("product_id", UUID.class),
                        row.getObject("variant_id", UUID.class), row.getString("title"), row.getString("merchant_url"),
                        new Money(row.getLong("price_minor"), row.getString("currency")),
                        row.getTimestamp("source_updated_at").toInstant(),
                        evidence(row.getString("variant_id"), row.getString("attributes")))).list();
        return new Results(candidates);
    }

    private static List<Evidence> evidence(String variant, String attributes) throws SQLException {
        var entries = new ArrayList<Evidence>();
        try {
            JSON.readTree(attributes).fields().forEachRemaining(entry -> {
                if (entry.getValue().isValueNode() && !entry.getValue().isNull()) {
                    entries.add(new Evidence(variant + "/" + entry.getKey(), entry.getKey(), entry.getValue().asText()));
                }
            });
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) {
            throw new SQLException("Invalid catalog attributes", invalid);
        }
        return entries;
    }

    public void authorizeDiscovery(Jwt jwt) {
        var tenant = verifiedTenant(jwt);
        boolean granted = db.sql("select commerce.may_use_discovery(?, ?, ?)").param(tenant)
                .param(jwt.getClaimAsString("iss")).param(jwt.getSubject()).query(Boolean.class).single();
        if (!granted) throw new AccessDeniedException("Discovery grant required");
    }

    @Transactional(readOnly = true, timeout = 5)
    public List<Candidate> discoverCandidates(Jwt jwt, Filters filters) {
        authorizeDiscovery(jwt);
        return search(jwt,filters).candidates();
    }

    private UUID verifiedTenant(Jwt jwt) {
        Object claim = jwt.getClaims().get("tenant_id");
        if (!(claim instanceof String id) || jwt.getSubject() == null || jwt.getExpiresAt() == null) {
            throw new AccessDeniedException("Missing catalog identity");
        }
        UUID tenant;
        try {
            tenant = UUID.fromString(id);
        } catch (IllegalArgumentException invalid) {
            throw new AccessDeniedException("Invalid tenant identity");
        }
        boolean allowed = db.sql("select commerce.is_catalog_member(?, ?, ?)").param(tenant)
                .param(jwt.getClaimAsString("iss")).param(jwt.getSubject()).query(Boolean.class).single();
        if (!allowed) {
            throw new AccessDeniedException("Catalog membership required");
        }
        return tenant;
    }
}

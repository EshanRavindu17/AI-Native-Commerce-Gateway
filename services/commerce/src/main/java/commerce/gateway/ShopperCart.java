package commerce.gateway;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/v1/carts")
public class ShopperCart {
    record Quantity(@NotNull @Min(1) @Max(999) Integer quantity) {}
    record Line(UUID variantId, String title, int quantity, long priceMinor, String currency, boolean available) {}
    record Cart(UUID id, long version, List<Line> items) {}

    private final JdbcClient db;
    private final CatalogSearch catalog;
    ShopperCart(JdbcClient db, CatalogSearch catalog) {
        this.db = db;
        this.catalog = catalog;
    }

    private UUID context(Jwt jwt) {
        UUID tenant = catalog.verifiedTenant(jwt);
        db.sql("""
                select set_config('commerce.tenant_id',?,true),
                       set_config('commerce.issuer',?,true), set_config('commerce.subject',?,true)
                """).param(tenant.toString()).param(jwt.getClaimAsString("iss")).param(jwt.getSubject()).query().singleRow();
        return tenant;
    }

    // The unique owner key makes opening an existing cart and concurrent first opens idempotent.
    @PostMapping
    @Transactional
    public ResponseEntity<Cart> open(@AuthenticationPrincipal Jwt jwt) {
        UUID tenant = context(jwt);
        db.sql("insert into commerce.cart (tenant_id,issuer,subject) values (?,?,?) on conflict do nothing")
                .param(tenant).param(jwt.getClaimAsString("iss")).param(jwt.getSubject()).update();
        var id = db.sql("select id from commerce.cart where tenant_id=? for share").param(tenant).query(UUID.class).single();
        return snapshot(id);
    }

    @PutMapping("/{id}/items/{variant}")
    @Transactional
    public ResponseEntity<Cart> put(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID variant,
            @RequestHeader(value="If-Match",required=false) String expected, @Valid @RequestBody Quantity body) {
        UUID tenant = context(jwt);
        advance(id,expected);
        int written = db.sql("""
                insert into commerce.cart_item (tenant_id,cart_id,variant_id,quantity)
                select v.tenant_id,?,v.id,? from commerce.variant v
                join commerce.product p on (p.tenant_id,p.id)=(v.tenant_id,v.product_id)
                join commerce.inventory i on (i.tenant_id,i.variant_id)=(v.tenant_id,v.id)
                where v.tenant_id=? and v.id=? and p.published and v.valid_until>statement_timestamp()
                  and i.on_hand-i.reserved>=?
                on conflict (tenant_id,cart_id,variant_id) do update set quantity=excluded.quantity
                """).param(id).param(body.quantity()).param(tenant).param(variant).param(body.quantity()).update();
        if (written==0) throw new ResponseStatusException(HttpStatus.CONFLICT,"Requested quantity unavailable");
        return snapshot(id);
    }

    @DeleteMapping("/{id}/items/{variant}")
    @Transactional
    public ResponseEntity<Cart> remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @PathVariable UUID variant,
            @RequestHeader(value="If-Match",required=false) String expected) {
        context(jwt);
        advance(id,expected);
        db.sql("delete from commerce.cart_item where cart_id=? and variant_id=?").param(id).param(variant).update();
        return snapshot(id);
    }

    private void advance(UUID id,String expected) {
        if (expected==null) throw new ResponseStatusException(HttpStatus.PRECONDITION_REQUIRED);
        var version = db.sql("select version from commerce.cart where id=? for update").param(id).query(Long.class)
                .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!expected.equals("\""+version+"\"")) throw new ResponseStatusException(HttpStatus.PRECONDITION_FAILED);
        db.sql("update commerce.cart set version=version+1 where id=?").param(id).update();
    }

    private ResponseEntity<Cart> snapshot(UUID id) {
        long version = db.sql("select version from commerce.cart where id=?").param(id).query(Long.class).single();
        var items = db.sql("""
                select v.id,p.title,c.quantity,v.price_minor,v.currency,
                    coalesce(p.published and v.valid_until>statement_timestamp() and i.on_hand-i.reserved>=c.quantity,false) as available
                from commerce.cart_item c join commerce.variant v on (v.tenant_id,v.id)=(c.tenant_id,c.variant_id)
                join commerce.product p on (p.tenant_id,p.id)=(v.tenant_id,v.product_id)
                left join commerce.inventory i on (i.tenant_id,i.variant_id)=(v.tenant_id,v.id)
                where c.cart_id=? order by p.title,v.id
                """).param(id).query((r,n)->new Line(r.getObject("id",UUID.class),r.getString("title"),
                        r.getInt("quantity"),r.getLong("price_minor"),r.getString("currency"),r.getBoolean("available"))).list();
        return ResponseEntity.ok().eTag("\""+version+"\"").body(new Cart(id,version,items));
    }
}

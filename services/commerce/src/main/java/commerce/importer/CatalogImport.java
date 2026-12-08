package commerce.importer;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.net.URI;
import java.nio.file.*;
import java.security.MessageDigest;
import java.sql.*;
import java.time.*;
import java.util.*;

/** Offline command. Credentials come from the operator environment. */
public final class CatalogImport {
    private static final ObjectMapper JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT).build();
    record Row(UUID productId, UUID variantId, String sku, String title, String category,
               String merchantUrl, Long priceMinor, String currency, Integer onHand,
               Map<String,String> attributes) {}
    record Listing(String title, String category, String url) {}
    record Snapshot(UUID tenantId, String snapshotAt, List<Row> variants) {}

    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("Expected tenant UUID, freshness hours, JSON file");
        UUID tenant = UUID.fromString(args[0]);
        Duration freshness = Duration.ofHours(Long.parseLong(args[1]));
        byte[] bytes;
        try (var input = Files.newInputStream(Path.of(args[2]))) {
            bytes = input.readNBytes(8_000_001);
        }
        if (bytes.length > 8_000_000) throw new IllegalArgumentException("Snapshot exceeds 8 MB");
        Snapshot snapshot = JSON.readValue(bytes, Snapshot.class);
        Instant observed = Instant.parse(snapshot.snapshotAt());
        Instant expires = observed.plus(freshness);
        if (!tenant.equals(snapshot.tenantId()) || observed.isAfter(Instant.now()) || !expires.isAfter(Instant.now()))
            throw new IllegalArgumentException("Tenant mismatch or snapshot outside freshness window");
        validate(snapshot.variants());
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        try (var db = DriverManager.getConnection(System.getenv("CATALOG_DATABASE_URL"),
                System.getenv("CATALOG_IMPORT_USER"), System.getenv("CATALOG_IMPORT_PASSWORD"))) {
            db.setAutoCommit(false);
            // The unique tenant key serializes all publishers, including concurrent first imports.
            int accepted = update(db, """
                    insert into commerce.catalog_snapshot as old (tenant_id,snapshot_at,valid_until,digest)
                    values (?,?,?,?) on conflict (tenant_id) do update set snapshot_at=excluded.snapshot_at,
                    valid_until=excluded.valid_until, digest=excluded.digest, imported_at=now()
                    where old.snapshot_at < excluded.snapshot_at
                    """, tenant, Timestamp.from(observed), Timestamp.from(expires), digest);
            if (accepted == 0) {
                try (var replay = db.prepareStatement("select digest = ? and valid_until = ? from commerce.catalog_snapshot where tenant_id = ?")) {
                    replay.setString(1,digest);
                    replay.setTimestamp(2,Timestamp.from(expires));
                    replay.setObject(3,tenant);
                    try (var result = replay.executeQuery()) {
                        if (!result.next() || !result.getBoolean(1)) throw new IllegalArgumentException("Stale or conflicting snapshot");
                    }
                }
            } else {
                update(db, "update commerce.product set published=false where tenant_id=?", tenant);
                update(db, "update commerce.variant set valid_until=now() where tenant_id=?", tenant);
                for (Row row : snapshot.variants()) write(db,tenant,row,observed,expires);
            }
            db.commit();
            System.out.println(accepted == 0 ? "Snapshot already imported" : "Imported " + snapshot.variants().size() + " variants");
        }
    }

    static void validate(List<Row> rows) {
        if (rows == null || rows.isEmpty()) throw new IllegalArgumentException("Empty snapshot");
        var ids = new HashSet<UUID>();
        var skus = new HashSet<String>();
        var products = new HashMap<UUID,Listing>();
        for (Row row : rows) {
            if (row == null || row.productId() == null || row.variantId() == null || !ids.add(row.variantId())
                    || !text(row.sku(),120) || !skus.add(row.sku()) || !text(row.title(),300) || !text(row.category(),80)
                    || !"LKR".equals(row.currency()) || row.priceMinor() == null || row.priceMinor() < 0
                    || row.onHand() == null || row.onHand() < 0 || !text(row.merchantUrl(),2048))
                throw new IllegalArgumentException("Invalid or duplicate catalog row");
            URI url = URI.create(row.merchantUrl());
            if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null)
                throw new IllegalArgumentException("Expected HTTPS listing URL");
            if (row.attributes() == null || row.attributes().size() > 32 || row.attributes().entrySet().stream()
                    .anyMatch(e -> !text(e.getKey(),64) || !text(e.getValue(),256)))
                throw new IllegalArgumentException("Invalid attributes");
            var listing = new Listing(row.title(),row.category(),row.merchantUrl());
            var previous = products.putIfAbsent(row.productId(),listing);
            if (previous != null && !previous.equals(listing)) throw new IllegalArgumentException("Conflicting product metadata");
        }
    }

    private static boolean text(String value,int max) {
        return value != null && !value.isBlank() && value.length() <= max && value.chars().noneMatch(Character::isISOControl);
    }

    private static void write(Connection db, UUID tenant, Row r, Instant observed, Instant expires) throws Exception {
        update(db, """
                insert into commerce.product (tenant_id,id,title,category,merchant_url,published) values (?,?,?,?,?,true)
                on conflict (tenant_id,id) do update set title=excluded.title,category=excluded.category,
                merchant_url=excluded.merchant_url,published=true
                """,tenant,r.productId(),r.title(),r.category(),r.merchantUrl());
        int updated = update(db, """
                insert into commerce.variant as v (tenant_id,id,product_id,sku,price_minor,currency,attributes,source_updated_at,valid_until)
                values (?,?,?,?,?,?,cast(? as jsonb),?,?) on conflict (tenant_id,id) do update set
                price_minor=excluded.price_minor,attributes=excluded.attributes,source_updated_at=excluded.source_updated_at,
                valid_until=excluded.valid_until where v.sku=excluded.sku and v.product_id=excluded.product_id
                """,tenant,r.variantId(),r.productId(),r.sku(),r.priceMinor(),r.currency(),JSON.writeValueAsString(r.attributes()),
                Timestamp.from(observed),Timestamp.from(expires));
        if (updated != 1) throw new IllegalArgumentException("Variant identity changed");
        update(db, """
                insert into commerce.inventory (tenant_id,variant_id,on_hand) values (?,?,?)
                on conflict (tenant_id,variant_id) do update set on_hand=excluded.on_hand
                """,tenant,r.variantId(),r.onHand());
    }

    private static int update(Connection db,String sql,Object... args) throws SQLException {
        try (var statement = db.prepareStatement(sql)) {
            for (int i=0;i<args.length;i++) statement.setObject(i+1,args[i]);
            return statement.executeUpdate();
        }
    }
}

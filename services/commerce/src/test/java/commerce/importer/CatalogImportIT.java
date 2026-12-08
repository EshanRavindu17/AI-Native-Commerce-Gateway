package commerce.importer;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class CatalogImportIT {
    // Merchant B is isolated from the HTTP tests' shopper in merchant A.
    static final String TENANT = "00000000-0000-0000-0000-000000000002";
    static final String ROW = """
            {"productId":"%s","variantId":"%s","sku":"TEST","title":"Imported keyboard","category":"keyboard",
             "merchantUrl":"https://example.invalid/keyboard","priceMinor":100,"currency":"LKR","onHand":1,
             "attributes":{"switch":"linear"}}
            """.formatted(TENANT,TENANT);

    @Test void importsReplaysAndRollsBackConflicts(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("fixture.json");
        String[] args = {TENANT,"24",file.toString()};
        var observed = Instant.now().minusSeconds(60).truncatedTo(java.time.temporal.ChronoUnit.SECONDS);
        String snapshot = """
                {"tenantId":"%s","snapshotAt":"%s","variants":[%s]}
                """.formatted(TENANT,observed,ROW);
        Files.writeString(file,snapshot);
        CatalogImport.main(args);
        CatalogImport.main(args);
        Files.writeString(file,snapshot.replace("linear","tactile"));
        assertThrows(IllegalArgumentException.class, () -> CatalogImport.main(args));
        try (var db = DriverManager.getConnection(System.getenv("CATALOG_DATABASE_URL"),
                System.getenv("CATALOG_IMPORT_USER"), System.getenv("CATALOG_IMPORT_PASSWORD"));
             var statement = db.createStatement()) {
            statement.executeUpdate("update commerce.inventory set reserved=1 where tenant_id='" + TENANT + "'");
            Files.writeString(file,snapshot.replace(observed.toString(),observed.plusSeconds(1).toString())
                    .replace("\"onHand\":1","\"onHand\":0").replace("linear","tactile"));
            assertThrows(SQLException.class, () -> CatalogImport.main(args));
            try (var result = statement.executeQuery("select attributes->>'switch' from commerce.variant where tenant_id='" + TENANT + "'")) {
                assertTrue(result.next());
                assertEquals("linear",result.getString(1));
            }
        }
    }
}

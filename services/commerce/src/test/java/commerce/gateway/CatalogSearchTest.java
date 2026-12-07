package commerce.gateway;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class CatalogSearchTest {
    private final CatalogSearch search = new CatalogSearch(null);
    private final Jwt token = Jwt.withTokenValue("unit").header("alg", "RS256").subject("shopper")
            .expiresAt(Instant.now().plusSeconds(60)).build();

    @Test void rejectsUnpairedBudgetBeforeQuerying() {
        var filters = new CatalogSearch.Filters(null, "", "LKR", 100L, null, List.of());
        assertEquals(422, assertThrows(ResponseStatusException.class,
                () -> search.search(token, filters)).getStatusCode().value());
    }

    @Test void missingTenantFailsClosed() {
        var filters = new CatalogSearch.Filters(null, "", "LKR", null, null, List.of());
        assertThrows(AccessDeniedException.class, () -> search.search(token, filters));
    }
}

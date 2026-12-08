package commerce.gateway;

import java.util.List;
import java.util.UUID;

interface DiscoveryProvider {
    CatalogSearch.Filters interpret(String message);
    List<Pick> rank(String message, List<CatalogSearch.Candidate> candidates);
    record Pick(UUID variantId, String evidenceId) {}
    final class Unavailable extends RuntimeException {
        Unavailable() { super("Discovery provider unavailable"); }
    }
}

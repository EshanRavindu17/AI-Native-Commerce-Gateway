package commerce.gateway;

import jakarta.validation.Valid;
import jakarta.validation.Validator;
import jakarta.validation.constraints.*;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Discovery {
    record Request(@NotBlank @Size(max=2000) String message, @Size(max=35) String locale) {}
    record Card(CatalogSearch.Candidate product, CatalogSearch.Evidence reason) {}
    record Result(String status,CatalogSearch.Filters filters,List<Card> cards,String traceId) {}
    private final CatalogSearch catalog;
    private final DiscoveryProvider provider;
    private final Validator validator;
    private final Semaphore capacity = new Semaphore(8);

    Discovery(CatalogSearch catalog,DiscoveryProvider provider,Validator validator) {
        this.catalog=catalog;
        this.provider=provider;
        this.validator=validator;
    }

    @PostMapping("/v1/discovery")
    Result discover(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody Request request) {
        catalog.authorizeDiscovery(jwt);
        if (!capacity.tryAcquire()) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        try {
            var filters = provider.interpret(request.message());
            if (filters==null) return result("clarify",null,List.of());
            if (!validator.validate(filters).isEmpty() || (filters.maxPriceMinor()==null)!=(filters.priceComparator()==null))
                throw new DiscoveryProvider.Unavailable();
            var first = catalog.discoverCandidates(jwt,filters);
            if (first.isEmpty()) return result("empty",filters,List.of());
            List<DiscoveryProvider.Pick> picks;
            try { picks = provider.rank(request.message(),first); }
            catch (DiscoveryProvider.Unavailable unavailable) { picks = List.of(); }
            var current = catalog.discoverCandidates(jwt,filters);
            var cards = new ArrayList<Card>();
            var products = new HashSet<UUID>();
            for (var pick : picks) {
                if (pick==null) continue;
                var original = first.stream().filter(c -> c.variantId().equals(pick.variantId())).findFirst();
                if (original.isEmpty()) continue;
                for (var c : current) {
                    if (!c.variantId().equals(pick.variantId()) || products.contains(c.productId())) continue;
                    var evidence = c.evidence().stream().filter(e -> e.id().equals(pick.evidenceId())
                            && original.get().evidence().contains(e)).findFirst().orElse(null);
                    if (pick.evidenceId()!=null && evidence==null) continue;
                    cards.add(new Card(c,evidence));
                    products.add(c.productId());
                    break;
                }
                if (cards.size()==3) break;
            }
            if (!cards.isEmpty()) return result("recommended",filters,cards);
            for (var c : current) {
                if (products.add(c.productId())) cards.add(new Card(c,null));
                if (cards.size()==3) break;
            }
            return result(cards.isEmpty() ? "empty" : "catalog_only",filters,cards);
        } catch (DiscoveryProvider.Unavailable unavailable) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Language service unavailable");
        } finally { capacity.release(); }
    }

    private Result result(String status,CatalogSearch.Filters filters,List<Card> cards) {
        return new Result(status,filters,cards,org.slf4j.MDC.get("traceId"));
    }
}

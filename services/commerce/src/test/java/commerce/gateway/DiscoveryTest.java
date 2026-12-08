package commerce.gateway;

import java.net.*;
import java.time.*;
import java.util.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

class DiscoveryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test void rejectsUnknownOrRepeatedTools() throws Exception {
        var adapter = new OpenAiDiscovery(json,"key","model");
        String call = "{\"type\":\"function_call\",\"name\":\"other\",\"arguments\":\"{}\"}";
        var unknown = json.readTree("{\"status\":\"completed\",\"output\":["+call+"]}");
        assertThrows(DiscoveryProvider.Unavailable.class,()->adapter.arguments(unknown,"searchProducts",false));
        var repeated = json.readTree("{\"status\":\"completed\",\"output\":["+call+","+call+"]}");
        assertThrows(DiscoveryProvider.Unavailable.class,()->adapter.arguments(repeated,"other",true));
    }

    @Test void boundsTimeWaitingForProvider() throws Exception {
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",exchange -> {try {Thread.sleep(250);} catch (InterruptedException e) {Thread.currentThread().interrupt();} finally {exchange.close();}});
        server.start();
        try {
            var endpoint=URI.create("http://127.0.0.1:"+server.getAddress().getPort()+"/");
            var adapter=new OpenAiDiscovery(json,"fixture","fixture",endpoint,Duration.ofMillis(50));
            assertThrows(DiscoveryProvider.Unavailable.class,()->adapter.interpret("keyboard"));
        } finally {server.stop(0);}
    }

    @Test void dropsWithdrawnProductAndRejectsForeignEvidence() {
        var provider=mock(DiscoveryProvider.class);
        var catalog=mock(CatalogSearch.class);
        var jwt=mock(Jwt.class);
        var filters=new CatalogSearch.Filters(null,"keyboard","LKR",null,null,List.of());
        var a=candidate("a");
        var b=candidate("b");
        when(provider.interpret("keyboard")).thenReturn(filters);
        when(catalog.discoverCandidates(jwt,filters)).thenReturn(List.of(a,b),List.of(b));
        when(provider.rank("keyboard",List.of(a,b))).thenReturn(List.of(
                new DiscoveryProvider.Pick(a.variantId(),"a"),new DiscoveryProvider.Pick(b.variantId(),"a")));
        try(var factory=Validation.buildDefaultValidatorFactory()) {
            var service=new Discovery(catalog,provider,factory.getValidator());
            var result=service.discover(jwt,new Discovery.Request("keyboard",null));
            assertEquals("catalog_only",result.status());
            assertEquals(List.of(new Discovery.Card(b,null)),result.cards());
        }
    }

    private CatalogSearch.Candidate candidate(String id) {
        return new CatalogSearch.Candidate(UUID.randomUUID(),UUID.randomUUID(),id,"https://example.invalid",
                new CatalogSearch.Money(100,"LKR"),Instant.now(),List.of(new CatalogSearch.Evidence(id,"switch","linear")));
    }
}

package commerce.gateway;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogHttpIT {
    @Autowired MockMvc mvc;
    @MockitoBean JwtDecoder decoder;
    static final String REQUEST = """
            {"query":"keyboard","currency":"LKR","preferredAttributes":[],"maxPriceMinor":2000000,"priceComparator":"lt"}
            """;

    @Test void accessAndPriceBoundary() throws Exception {
        var token = Jwt.withTokenValue("member").header("alg","RS256").issuer("https://issuer.invalid")
                .subject("member").claim("scope","catalog.read").expiresAt(Instant.now().plusSeconds(60))
                .claim("tenant_id","00000000-0000-0000-0000-000000000001").build();
        when(decoder.decode("member")).thenReturn(token);
        when(decoder.decode("outsider")).thenReturn(Jwt.withTokenValue("outsider").headers(h -> h.putAll(token.getHeaders()))
                .claims(c -> c.putAll(token.getClaims())).subject("outsider").build());
        mvc.perform(post("/v1/products/search")).andExpect(status().isUnauthorized());
        mvc.perform(post("/v1/products/search").header("Authorization","Bearer outsider")
                .contentType("application/json").content(REQUEST)).andExpect(status().isForbidden());
        mvc.perform(post("/v1/products/search").header("Authorization","Bearer member")
                .contentType("application/json").content(REQUEST)).andExpect(status().isOk())
                .andExpect(jsonPath("$.candidates.length()").value(0));
        mvc.perform(post("/v1/products/search").header("Authorization","Bearer member")
                .contentType("application/json").content(REQUEST.replace("\"lt\"","\"lte\"")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.candidates.length()").value(1))
                .andExpect(jsonPath("$.candidates[0].title").value("Fixture keyboard A"))
                .andExpect(jsonPath("$.candidates[0].evidence[0].id").value("00000000-0000-0000-0000-000000000001/switch"))
                .andExpect(jsonPath("$.candidates[0].evidence[0].value").value("tactile"));
    }
}

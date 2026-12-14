package commerce.gateway;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ShopperCartIT {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean JwtDecoder decoder;
    static final String A="00000000-0000-0000-0000-000000000001", B="00000000-0000-0000-0000-000000000002";

    String credential(String subject,String tenant,String scope) {
        var key=subject+"-"+tenant+"-"+scope;
        var jwt=Jwt.withTokenValue(key).header("alg","RS256").issuer("https://issuer.invalid").subject(subject)
                .expiresAt(Instant.now().plusSeconds(60)).claim("scope",scope).claim("tenant_id",tenant).build();
        when(decoder.decode(key)).thenReturn(jwt);
        return "Bearer "+key;
    }

    @Test void restrictedEditsAndFailedMutationPreserveVersion() throws Exception {
        var owner=credential("member",A,"cart.write");
        mvc.perform(post("/v1/carts").header("Authorization",credential("member",A,"catalog.read")))
                .andExpect(status().isForbidden());
        var response=mvc.perform(post("/v1/carts").header("Authorization",owner)).andExpect(status().isOk())
                .andReturn().getResponse();
        String id=json.readTree(response.getContentAsString()).required("id").asText();
        String path="/v1/carts/"+id+"/items/"+A;
        mvc.perform(post("/v1/carts").header("Authorization",owner)).andExpect(jsonPath("$.id").value(id));
        for (var stranger : new String[]{credential("other-member",A,"cart.write"),credential("member",B,"cart.write")}) {
            mvc.perform(delete(path).header("Authorization",stranger).header("If-Match","\"0\"")).andExpect(status().isNotFound());
        }
        mvc.perform(put(path).header("Authorization",owner).contentType("application/json").content("{\"quantity\":1}"))
                .andExpect(status().is(428));
        mvc.perform(put(path).header("Authorization",owner).header("If-Match","\"0\"")
                .contentType("application/json").content("{\"quantity\":2}")).andExpect(status().isConflict());
        mvc.perform(put(path).header("Authorization",owner).header("If-Match","\"0\"")
                .contentType("application/json").content("{\"quantity\":1}")).andExpect(status().isOk())
                .andExpect(header().string("ETag","\"1\"")).andExpect(jsonPath("$.items[0].quantity").value(1));
    }
}

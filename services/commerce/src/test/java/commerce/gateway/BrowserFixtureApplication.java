package commerce.gateway;

import java.net.URI;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

// Loaded explicitly from test-classes by Playwright. Excluded from the packaged application.
@TestConfiguration
public class BrowserFixtureApplication {
    public static void main(String[] args) {
        SpringApplication.run(new Class<?>[]{CommerceApplication.class,BrowserFixtureApplication.class},args);
    }
    @Bean @Primary
    DiscoveryProvider fixtureProvider(ObjectMapper json) {
        return new OpenAiDiscovery(json,"fixture","fixture",URI.create("http://127.0.0.1:17891/responses"),java.time.Duration.ofSeconds(2));
    }
}

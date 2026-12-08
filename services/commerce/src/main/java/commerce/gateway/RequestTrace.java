package commerce.gateway;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.slf4j.*;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(-200)
class RequestTrace extends OncePerRequestFilter {
    private static final Logger log=LoggerFactory.getLogger(RequestTrace.class);
    protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain)
            throws ServletException,IOException {
        String id=UUID.randomUUID().toString();
        res.setHeader("X-Trace-Id",id);
        try (var context=MDC.putCloseable("traceId",id)) {
            chain.doFilter(req,res);
            log.info("traceId={} method={} status={}",id,req.getMethod(),res.getStatus());
        }
    }
}

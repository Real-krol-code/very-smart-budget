package org.example.samebank;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Component
class ServiceTokenFilter extends OncePerRequestFilter {
    static final String CLIENT_ATTR = "sameBankClientId";
    private static final Pattern CLIENT_PATH = Pattern.compile("^/v1/clients/([^/]+)/");

    private final SameBankProps props;
    ServiceTokenFilter(SameBankProps props) { this.props = props; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String uri = req.getRequestURI();
        if (uri.startsWith("/actuator") || uri.startsWith("/swagger-ui") || uri.startsWith("/v3/api-docs")) {
            chain.doFilter(req, res);
            return;
        }
        String clientId = props.clientForToken(req.getHeader("X-Service-Token"));
        if (clientId == null) {
            res.setStatus(401);
            res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"invalid or missing service token\"}");
            return;
        }
        Matcher m = CLIENT_PATH.matcher(uri);
        if (m.find() && !m.group(1).equals(clientId)) {
            res.setStatus(403);
            res.setContentType("application/json");
            res.getWriter().write("{\"error\":\"token does not belong to this client\"}");
            return;
        }
        req.setAttribute(CLIENT_ATTR, clientId);
        chain.doFilter(req, res);
    }
}

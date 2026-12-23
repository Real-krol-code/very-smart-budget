package org.example.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.web.util.matcher.IpAddressMatcher;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Resolves the address used for rate limiting.
 *
 * <p>Forwarding headers are accepted only when the direct peer (remoteAddr)
 * belongs to an explicitly configured trusted proxy network. The header is
 * parsed from right to left so a client cannot prepend a forged address.
 * With no trusted proxies configured (the default), X-Forwarded-For is
 * ignored completely.</p>
 */
@Component
public class ClientIpResolver {

    private static final Pattern IPV4 = Pattern.compile("\\d{1,3}(\\.\\d{1,3}){3}");
    private static final Pattern IPV6 = Pattern.compile("[0-9A-Fa-f:.]+");

    private final List<IpAddressMatcher> trustedProxies;

    public ClientIpResolver(
            @Value("${app.rate-limit.trusted-proxies:}") String trustedProxies
    ) {
        this.trustedProxies = parseTrustedProxies(trustedProxies);
    }

    public String resolve(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();

        if (!isTrusted(remoteAddress)) {
            return remoteAddress;
        }

        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor == null || forwardedFor.isBlank()) {
            return remoteAddress;
        }

        String[] candidates = forwardedFor.split(",", -1);
        for (int index = candidates.length - 1; index >= 0; index--) {
            String candidate = candidates[index].strip();
            if (!isIpLiteral(candidate)) {
                // A trusted proxy should not relay a malformed chain. Fail
                // closed and keep limiting by the proxy's own address.
                return remoteAddress;
            }
            if (!isTrusted(candidate)) {
                return candidate;
            }
        }

        return remoteAddress;
    }

    private boolean isTrusted(String address) {
        if (!isIpLiteral(address)) {
            return false;
        }
        for (IpAddressMatcher matcher : trustedProxies) {
            if (matcher.matches(address)) {
                return true;
            }
        }
        return false;
    }

    static boolean isIpLiteral(String value) {
        if (value == null || value.isEmpty() || value.length() > 45) {
            return false;
        }

        boolean ipv6 = value.indexOf(':') >= 0;
        if (ipv6) {
            if (!IPV6.matcher(value).matches()
                    || value.indexOf(':') == value.lastIndexOf(':')) {
                return false;
            }
        } else if (!IPV4.matcher(value).matches()) {
            return false;
        }

        try {
            InetAddress.getByName(value);
            return true;
        } catch (UnknownHostException exception) {
            return false;
        }
    }

    static List<IpAddressMatcher> parseTrustedProxies(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }

        List<IpAddressMatcher> matchers = new ArrayList<>();
        for (String part : value.split(",")) {
            String candidate = part.strip();
            if (candidate.isEmpty()) {
                continue;
            }
            try {
                matchers.add(new IpAddressMatcher(candidate));
            } catch (IllegalArgumentException exception) {
                throw new IllegalArgumentException(
                        "Invalid trusted proxy address: " + candidate, exception
                );
            }
        }
        return List.copyOf(matchers);
    }
}

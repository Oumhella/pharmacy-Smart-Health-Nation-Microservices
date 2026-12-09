package com.g4.mscertificationdmia.evaluation;

import com.g4.mscertificationdmia.api.ApiException;
import com.g4.mscertificationdmia.config.S2Properties;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * SSRF protection for the researcher's prediction endpoint (spec 4.2 guards, 10.4):
 * HTTPS only, no credentials in the URL, and the host must not resolve to a loopback, private, link-local,
 * multicast or unspecified address. Hosts in the explicit allow-list (demo) may use HTTP and private addresses.
 * Checked when the URL is registered AND again before every run (DNS can change in between).
 */
@Component
public class PredictionUrlGuard {

    private final Set<String> allowedHosts;

    public PredictionUrlGuard(S2Properties.Evaluation props) {
        this.allowedHosts = props.prediction().allowedHosts().stream()
                .map(h -> h.trim().toLowerCase(Locale.ROOT))
                .filter(h -> !h.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /** Returns the normalized URI, or throws 422 PREDICTION_ENDPOINT_INVALID. */
    public URI validate(String url) {
        URI uri;
        try {
            uri = new URI(url == null ? "" : url.trim()).normalize();
        } catch (URISyntaxException e) {
            throw invalid("The prediction endpoint is not a valid URL.");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (host.isEmpty() || !(scheme.equals("https") || scheme.equals("http"))) {
            throw invalid("The prediction endpoint must be an absolute HTTPS URL.");
        }
        if (uri.getRawUserInfo() != null) {
            throw invalid("Credentials are not allowed in the URL; use the apiKey field.");
        }
        if (uri.getRawFragment() != null) {
            throw invalid("Fragments are not allowed in the prediction endpoint URL.");
        }
        boolean allowListed = allowedHosts.contains(host);
        if (!allowListed && !scheme.equals("https")) {
            throw invalid("The prediction endpoint must use HTTPS.");
        }
        if (!allowListed) {
            InetAddress[] addresses;
            try {
                addresses = InetAddress.getAllByName(host);
            } catch (UnknownHostException e) {
                throw invalid("The prediction endpoint host cannot be resolved.");
            }
            for (InetAddress a : addresses) {
                if (isInternal(a)) {
                    throw invalid("The prediction endpoint must not point to a private or local network address.");
                }
            }
        }
        return uri;
    }

    static boolean isInternal(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            int first = b[0] & 0xFF, second = b[1] & 0xFF;
            return first == 0                                   // "this" network
                    || (first == 100 && second >= 64 && second <= 127)   // carrier-grade NAT
                    || (first == 169 && second == 254)            // link-local / cloud metadata
                    || (first == 198 && (second == 18 || second == 19)); // benchmarking
        }
        if (b.length == 16) {
            return (b[0] & 0xFE) == 0xFC;                         // IPv6 unique local fc00::/7
        }
        return false;
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "PREDICTION_ENDPOINT_INVALID", message);
    }
}

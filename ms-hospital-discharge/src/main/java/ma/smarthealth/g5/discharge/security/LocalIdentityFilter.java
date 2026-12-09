package ma.smarthealth.g5.discharge.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.time.Instant;
import java.util.List;

/** Local-only simulation; never register this filter in a real profile. */
public class LocalIdentityFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() == null && request.getHeader("Authorization") == null) {
            String role = "MEDECIN".equals(request.getHeader("X-Local-Role")) ? "MEDECIN" : "RECEPTIONNISTE";
            if (request.getHeader("X-User-Roles") != null) role = request.getHeader("X-User-Roles").trim();
            String hospital = request.getHeader("X-Active-Hospital");
            if ((hospital == null || hospital.isBlank()) && "RECEPTIONNISTE".equals(role) && request.getCookies()!=null) {
                for (var cookie : request.getCookies()) if ("g5_local_hospital".equals(cookie.getName()) && ("HOSP-001".equals(cookie.getValue()) || "CHU-TET-01".equals(cookie.getValue()))) hospital=cookie.getValue();
            }
            if (hospital == null || hospital.isBlank()) hospital = role.equals("MEDECIN") ? "HOSP-001" : "CHU-TET-01";
            String uid = request.getHeader("X-User-Uid");
            if (uid == null || uid.isBlank()) uid = role.equals("MEDECIN") ? "DOC-LOCAL-001" : "REC-LOCAL-001";
            List<String> hospitals = role.equals("MEDECIN") && uid.equals("DOC-LOCAL-001") ? List.of("HOSP-001")
                    : role.equals("RECEPTIONNISTE") && uid.equals("REC-LOCAL-001") ? List.of("HOSP-001", "CHU-TET-01")
                    : role.equals("RECEPTIONNISTE") && uid.equals("REC-OTHER-01") ? List.of("CHU-CASA-01") : List.of();
            Jwt token = Jwt.withTokenValue("local-simulation").header("alg", "none").subject(uid)
                    .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600))
                    .claim("uid", uid).claim("roles", List.of(role)).claim("inpe", "TEST-INPE-001")
                    .claim("etablissement_actif", hospital).claim("etablissements", hospitals).build();
            SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(token, List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_" + role))));
        }
        chain.doFilter(request, response);
    }
}

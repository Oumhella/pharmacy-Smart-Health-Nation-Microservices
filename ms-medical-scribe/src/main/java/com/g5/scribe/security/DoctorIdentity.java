package com.g5.scribe.security;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
@Component
public class DoctorIdentity {
 public String requireDoctor() {
  var a=SecurityContextHolder.getContext().getAuthentication();
  if(a==null || !a.isAuthenticated() || a.getAuthorities().stream().noneMatch(r->r.getAuthority().equals("ROLE_MEDECIN")))
   throw new AccessDeniedException("Acces reserve au medecin");
  if(a instanceof org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken token){
   var jwt=token.getToken();
   String uid=jwt.getClaimAsString("uid"),inpe=jwt.getClaimAsString("inpe"),hospital=jwt.getClaimAsString("etablissement_actif");
   Object assigned=jwt.getClaim("etablissements");
   if(uid==null||uid.isBlank()||inpe==null||inpe.isBlank()||hospital==null||hospital.isBlank()
     ||!(assigned instanceof java.util.List<?> hospitals)||!hospitals.contains(hospital))
    throw new AccessDeniedException("Identite professionnelle ou etablissement G1 incomplet");
   var attributes=org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
   if(attributes instanceof org.springframework.web.context.request.ServletRequestAttributes servlet){
    String requested=servlet.getRequest().getHeader("X-Active-Hospital-Id");
    if(requested!=null&&!hospital.equals(requested))throw new AccessDeniedException("Etablissement actif incoherent");
   }
   return inpe;
  }
  // Non-JWT authentication exists only in the explicitly enabled local/test security chains.
  return a.getName();
 }
}

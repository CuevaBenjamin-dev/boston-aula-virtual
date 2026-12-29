package pe.boston.erp.plataforma;

import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

/** Autorización técnica compartida. La condición de Persona no concede permiso ERP. */
public final class AccesoErp {
  private AccesoErp() {}

  public static boolean gestionaErp(String rol) {
    return "DIRECCION".equals(rol) || "COORDINACION".equals(rol);
  }

  static OidcUser usuario(Authentication auth) {
    return auth instanceof OAuth2AuthenticationToken token
        && token.getPrincipal() instanceof OidcUser oidc ? oidc : null;
  }

  public static String rol(Authentication auth) {
    OidcUser usuario = usuario(auth);
    return usuario == null ? null : usuario.getClaimAsString("tipo");
  }

  public static String actor(Authentication auth) {
    OidcUser usuario = usuario(auth);
    if (usuario == null) throw new SecurityException("Sesión ERP requerida");
    if (!gestionaErp(usuario.getClaimAsString("tipo"))) throw new SecurityException("Rol ERP no autorizado");
    return usuario.getSubject();
  }
}

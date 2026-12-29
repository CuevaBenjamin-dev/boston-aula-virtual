package pe.boston.erp.personas.application;

import java.util.UUID;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Component;
import pe.boston.erp.personas.api.PersonaDto.Capacidades;
import pe.boston.erp.plataforma.AccesoErp;

/** El ERP solo admite Dirección y Coordinación; las condiciones personales no otorgan roles. */
@Component
public class AutorizacionPersonas {
  public record Actor(String sub, String rol, String ambito, UUID referencia) {}

  public Actor actor(Authentication autenticacion) {
    if (!(autenticacion instanceof OAuth2AuthenticationToken token)
        || !(token.getPrincipal() instanceof OidcUser oidc)) throw new AccesoDenegado();
    String rol = oidc.getClaimAsString("tipo");
    if (!AccesoErp.gestionaErp(rol)) throw new AccesoDenegado();
    String ambito = oidc.getClaimAsString("personas_ambito");
    UUID referencia = null;
    try { referencia = UUID.fromString(oidc.getClaimAsString("referencia_erp")); }
    catch (IllegalArgumentException | NullPointerException ignored) { /* No concede acceso por ausencia de referencia. */ }
    return new Actor(oidc.getSubject(), rol, ambito, referencia);
  }

  public void registrar(Actor actor) {
    gestionar(actor);
  }

  public void eliminarRegistroIncorrecto(Actor actor) {
    gestionar(actor);
  }

  public void consultar(Actor actor, UUID persona) {
    gestionar(actor);
  }

  public void gestionar(Actor actor) {
    if (!AccesoErp.gestionaErp(actor.rol())) throw new AccesoDenegado();
  }

  public void identidad(Actor actor) {
    gestionar(actor);
  }

  public void contacto(Actor actor, UUID persona) {
    gestionar(actor);
  }

  public Capacidades capacidades(Actor actor) {
    boolean gestor = AccesoErp.gestionaErp(actor.rol());
    return new Capacidades(gestor,gestor,gestor,gestor,gestor,gestor,gestor,false,null);
  }

  public static final class AccesoDenegado extends RuntimeException {}
}

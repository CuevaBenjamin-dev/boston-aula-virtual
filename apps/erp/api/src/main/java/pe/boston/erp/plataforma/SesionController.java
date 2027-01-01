package pe.boston.erp.plataforma;

import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Único contrato técnico para la sesión del nuevo ERP Web. */
@RestController
public class SesionController {
  public record Sesion(boolean autenticado, String usuario, String rol, String csrf, java.util.List<String> modulos) {}
  private final PermisosModulos permisos;
  public SesionController(PermisosModulos permisos) { this.permisos=permisos; }

  @GetMapping("/api/erp/v1/sesion")
  public Sesion sesion(Authentication autenticacion, CsrfToken csrf) {
    var usuario = AccesoErp.usuario(autenticacion);
    String rol = AccesoErp.rol(autenticacion);
    return new Sesion(AccesoErp.gestionaErp(rol), usuario == null ? null : autenticacion.getName(), rol,
        csrf.getToken(),permisos.modulos(rol));
  }
}

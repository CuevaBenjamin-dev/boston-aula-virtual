package pe.boston.aula;

import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api") public class SesionController {
  private final UsuarioActual usuario;
  public SesionController(UsuarioActual usuario) { this.usuario=usuario; }
  @GetMapping("/sesion") public Map<String,Object> sesion(Authentication auth, CsrfToken csrf,
      jakarta.servlet.http.HttpServletRequest solicitud) {
    if ("RECURSOS_HUMANOS".equals(usuario.tipo(auth)))
      throw new org.springframework.web.server.ResponseStatusException(HttpStatus.FORBIDDEN);
    var perfil=new java.util.HashMap<>(usuario.perfil(auth));
    perfil.put("csrfToken",csrf.getToken());
    if (solicitud.getAttribute(AccesoAula.ATRIBUTO) instanceof AccesoAula acceso) {
      perfil.put("perfilAula",acceso.perfil());
      perfil.put("modulosAula",acceso.modulos());
    }
    return perfil;
  }
}

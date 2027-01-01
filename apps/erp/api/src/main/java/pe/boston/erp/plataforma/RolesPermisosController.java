package pe.boston.erp.plataforma;

import java.util.List;
import java.util.Set;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/erp/v1/administracion/roles")
class RolesPermisosController {
  record Rol(String rol,List<String> modulos) {}
  record Cambio(Set<String> modulos) {}
  private final PermisosModulos permisos;
  RolesPermisosController(PermisosModulos permisos) { this.permisos=permisos; }

  @GetMapping
  List<Rol> listar() {
    return PermisosModulos.ROLES.stream().map(rol -> new Rol(rol,permisos.modulos(rol))).toList();
  }

  @PutMapping("/{rol}")
  Rol guardar(@PathVariable String rol,@RequestBody Cambio cambio,Authentication actual) {
    if (!"ADMINISTRADOR".equals(AccesoErp.rol(actual)))
      throw new org.springframework.security.access.AccessDeniedException("Administración requerida");
    permisos.guardar(rol,cambio.modulos(),actual.getName());
    return new Rol(rol,permisos.modulos(rol));
  }
}

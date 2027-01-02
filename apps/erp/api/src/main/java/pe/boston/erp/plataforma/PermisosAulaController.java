package pe.boston.erp.plataforma;

import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
class PermisosAulaController {
  private final PermisosAula permisos;
  PermisosAulaController(PermisosAula permisos) { this.permisos=permisos; }

  @GetMapping("/api/erp/v1/administracion/roles/aula")
  List<PermisosAula.Perfil> perfiles() {
    return PermisosAula.PERFILES.stream().map(permisos::perfil).toList();
  }

  @PutMapping("/api/erp/v1/administracion/roles/aula/{perfil}")
  PermisosAula.Perfil guardar(@PathVariable String perfil,@RequestBody RolesPermisosController.Cambio datos,
      Authentication actor) {
    return permisos.guardar(perfil,datos.modulos(),AccesoErp.actor(actor));
  }

  @GetMapping("/api/erp/v1/integracion/permisos-aula/{persona}")
  ResponseEntity<PermisosAula.Acceso> acceso(@PathVariable UUID persona,@RequestParam String tipo) {
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(permisos.acceso(persona,tipo));
  }

  @ExceptionHandler(IllegalArgumentException.class)
  ResponseEntity<java.util.Map<String,String>> invalido(IllegalArgumentException error) {
    return ResponseEntity.badRequest().body(java.util.Map.of("mensaje",error.getMessage()));
  }
}

# Boston Identidad — límite de esta reestructuración

`services/identidad` mantiene la emisión OIDC/JWT y sus seis migraciones Flyway en `identidad_boston`. Este cambio sólo reorganizó su ruta y actualizó Java 25 / Spring Boot 4.1.2; no modificó su lógica de cuentas. La [documentación histórica de Identidad](../historico/identidad-institucional.md) se conserva como referencia.

Para SIAGIE 2026, la reserva interna de una cuenta estudiantil admite `codigoSiagie=true` y un usuario numérico textual de hasta 24 caracteres. V11 permite usar ese identificador en la solicitud familiar, con contraste institucional del ERP, resguardo y controles de activación existentes.

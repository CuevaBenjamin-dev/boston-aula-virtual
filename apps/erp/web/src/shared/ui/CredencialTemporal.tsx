export type Credencial = { usuario: string; claveTemporal: string }

export function CredencialTemporal({ datos, cerrar }: { datos: Credencial; cerrar: () => void }) {
  return <section className="per-panel" aria-label="Contraseña temporal">
    <strong>Contraseña temporal</strong>
    <p>Entrega estos datos en privado. La persona deberá cambiar la contraseña al ingresar.</p>
    <dl className="per-datos">
      <dt>Usuario</dt><dd>{datos.usuario}</dd>
      <dt>Contraseña temporal</dt><dd><code>{datos.claveTemporal}</code></dd>
    </dl>
    <button type="button" className="per-secundario" onClick={cerrar}>Ocultar credencial</button>
  </section>
}

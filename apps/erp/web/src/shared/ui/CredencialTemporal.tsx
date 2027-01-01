import { useState } from 'react'

export type Credencial = { usuario: string; claveTemporal: string }

export function CredencialTemporal({ datos, cerrar, cambioObligatorio = true, copiar = false }: {
  datos: Credencial; cerrar: () => void; cambioObligatorio?: boolean; copiar?: boolean
}) {
  const [mensaje, setMensaje] = useState('')
  return <section className="per-panel" aria-label="Contraseña temporal">
    <strong>{cambioObligatorio ? 'Contraseña temporal' : 'Credenciales iniciales'}</strong>
    <p>Entrega estos datos en privado. {cambioObligatorio
      ? 'La persona deberá cambiar la contraseña al ingresar.'
      : 'El docente puede cambiar su contraseña en Mi cuenta.'}</p>
    <dl className="per-datos">
      <dt>Usuario</dt><dd>{datos.usuario}</dd>
      <dt>{cambioObligatorio ? 'Contraseña temporal' : 'Contraseña inicial'}</dt><dd><code>{datos.claveTemporal}</code></dd>
    </dl>
    {copiar && <button type="button" className="per-secundario" onClick={() => {
      void navigator.clipboard.writeText(`Usuario: ${datos.usuario}\nContraseña: ${datos.claveTemporal}`)
        .then(() => setMensaje('Credenciales copiadas.'), () => setMensaje('No se pudo acceder al portapapeles.'))
    }}>Copiar credenciales</button>}
    {mensaje && <span role="status">{mensaje}</span>}
    <button type="button" className="per-secundario" onClick={cerrar}>Ocultar credencial</button>
  </section>
}

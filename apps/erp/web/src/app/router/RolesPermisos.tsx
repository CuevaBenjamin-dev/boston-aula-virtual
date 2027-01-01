import { useEffect, useState } from 'react'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { modulos } from '../../shared/lib/modulos'
import './roles-permisos.css'

type Rol = { rol: string; modulos: string[] }
const ruta = '/administracion/roles'
const nombres: Record<string,string> = {
  ADMINISTRADOR: 'Administrador', DIRECCION: 'Dirección', COORDINACION: 'Coordinación',
  RECURSOS_HUMANOS: 'Recursos Humanos',
}
const disponibles = [{ ruta: 'inicio', nombre: 'Inicio' }, ...modulos,
  { ruta: 'solicitudes', nombre: 'Solicitudes de acceso' }]

export function RolesPermisos({ sesion, alGuardar }: { sesion: Sesion; alGuardar: () => void }) {
  const [roles, setRoles] = useState<Rol[]>([])
  const [rol, setRol] = useState('DIRECCION')
  const [seleccion, setSeleccion] = useState<string[]>([])
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState('')
  const [error, setError] = useState('')
  useEffect(() => {
    void erp<Rol[]>(ruta, sesion).then(filas => {
      setRoles(filas)
      setSeleccion(filas.find(item => item.rol === 'DIRECCION')?.modulos ?? [])
    }).catch(e => setError(e.message))
  }, [sesion])

  async function guardar() {
    setError(''); setMensaje(''); setGuardando(true)
    try {
      const item = await erp<Rol>(ruta + '/' + rol, sesion, 'PUT', { modulos: seleccion })
      setRoles(actual => actual.map(fila => fila.rol === rol ? item : fila))
      setMensaje('Permisos guardados.')
      alGuardar()
    } catch (e) {
      setError(e instanceof Error ? e.message : 'No se pudieron guardar los permisos.')
    } finally { setGuardando(false) }
  }

  return <div className="pagina roles-permisos">
    <section className="per-panel">
      <div className="per-panel-cabecera"><h2>Roles</h2></div>
      <div className="roles-opciones">{roles.map(item =>
        <button className="per-secundario" type="button" key={item.rol} disabled={guardando}
          aria-pressed={rol === item.rol} onClick={() => {
            setRol(item.rol); setSeleccion(item.modulos); setMensaje(''); setError('')
          }}>{nombres[item.rol] ?? item.rol}</button>)}</div>
    </section>
    <section className="per-panel">
      <div className="per-panel-cabecera"><h2>Módulos de {nombres[rol]}</h2></div>
      {error && <p className="per-aviso" role="alert">{error}</p>}
      {mensaje && <p role="status">{mensaje}</p>}
      {roles.length > 0 && <>
        <fieldset className="roles-casillas" disabled={guardando}>
          <legend className="sr-only">Accesos de {nombres[rol]}</legend>
          {disponibles.map(modulo => <label key={modulo.ruta}>
            <input type="checkbox" checked={seleccion.includes(modulo.ruta)} onChange={e =>
              setSeleccion(e.target.checked ? [...seleccion, modulo.ruta] : seleccion.filter(item => item !== modulo.ruta))} />
            {modulo.nombre}
          </label>)}
        </fieldset>
        <button type="button" className="boton-principal" disabled={guardando} onClick={() => void guardar()}>Guardar permisos</button>
      </>}
    </section>
  </div>
}

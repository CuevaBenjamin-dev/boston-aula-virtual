import { useEffect, useState } from 'react'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { modulos } from '../../shared/lib/modulos'
import './roles-permisos.css'

type Modulo = { ruta: string; nombre: string }
type Rol = { rol: string; modulos: string[]; disponibles?: Modulo[] }
const ruta = '/administracion/roles'
const nombres: Record<string,string> = {
  ADMINISTRADOR: 'Administrador', DIRECCION: 'Dirección', COORDINACION: 'Coordinación',
  RECURSOS_HUMANOS: 'Recursos Humanos', ESTUDIANTE: 'Estudiante',
  DOCENTE_ACTIVO: 'Docente activo', DOCENTE_INACTIVO: 'Docente inactivo',
}
const disponibles = [{ ruta: 'inicio', nombre: 'Inicio' }, ...modulos,
  { ruta: 'solicitudes', nombre: 'Solicitudes de acceso' }]

export function RolesPermisos({ sesion, alGuardar }: { sesion: Sesion; alGuardar: () => void }) {
  const [aula, setAula] = useState(false)
  return <>
    <div className="per-acciones" role="group" aria-label="Entorno de permisos">
      <button type="button" className="per-secundario" aria-pressed={!aula} onClick={() => setAula(false)}>ERP</button>
      <button type="button" className="per-secundario" aria-pressed={aula} onClick={() => setAula(true)}>Aula Virtual</button>
    </div>
    <EditorPermisos key={String(aula)} sesion={sesion} alGuardar={alGuardar} aula={aula} />
  </>
}

function EditorPermisos({ sesion, alGuardar, aula }: { sesion: Sesion; alGuardar: () => void; aula: boolean }) {
  const destino = ruta + (aula ? '/aula' : '')
  const inicial = aula ? 'ESTUDIANTE' : 'DIRECCION'
  const [roles, setRoles] = useState<Rol[]>([])
  const [rol, setRol] = useState(inicial)
  const [seleccion, setSeleccion] = useState<string[]>([])
  const [guardando, setGuardando] = useState(false)
  const [mensaje, setMensaje] = useState('')
  const [error, setError] = useState('')
  useEffect(() => {
    void erp<Rol[]>(destino, sesion).then(filas => {
      setRoles(filas)
      setSeleccion(filas.find(item => item.rol === inicial)?.modulos ?? [])
    }).catch(e => setError(e.message))
  }, [sesion, destino, inicial])

  async function guardar() {
    setError(''); setMensaje(''); setGuardando(true)
    try {
      const item = await erp<Rol>(destino + '/' + rol, sesion, 'PUT', { modulos: seleccion })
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
          {(roles.find(item => item.rol === rol)?.disponibles ?? disponibles).map(modulo => <label key={modulo.ruta}>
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

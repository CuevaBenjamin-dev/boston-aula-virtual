import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { rutaSolicitudesAcceso as ruta, solicitudesAccesoActualizadas } from '../solicitudesAcceso'

type Solicitud = { id: string; anio: number; recibido: string; apoderado_dni: string; apoderado_nombre: string; recordatorio: boolean }
type Pagina = { total: number; solicitudes: Solicitud[] }
type Estudiante = {
  dni: string; estado: string; declarado: string; ficha: {id: string; nombre: string} | null; coincidencia: string
  matriculas: {id: string; anio: number; estado: string}[]; libretas2026: number; cuenta: string; elegible: boolean; previamenteActivada: boolean
}
const textos: Record<string,string> = {
  COINCIDE: 'DNI y nombre coinciden', SIN_FICHA: 'Sin ficha institucional', DNI_AMBIGUO: 'DNI ambiguo',
  NOMBRE_ABREVIADO: 'DNI coincide · Nombre abreviado, requiere verificación manual',
  NOMBRE_DISTINTO: 'Nombre distinto al registrado', SIN_CUENTA: 'Sin cuenta', PERSONALIZADA: 'Contraseña personalizada',
  TEMPORAL: 'Cuenta con contraseña temporal', EN_RESGUARDO: 'Cuenta en resguardo', BLOQUEADA: 'Cuenta bloqueada',
  CONFLICTO: 'Conflicto en Identidad', HABILITADA: 'Acceso habilitado', ORIENTACION: 'Requiere orientación',
  RECHAZADA: 'Rechazada',
}

export function SolicitudesAcceso({ sesion }: { sesion: Sesion }) {
  const [pagina, cambiarPagina] = useState(0)
  const [historial, setHistorial] = useState(false)
  const [confirmarActualizacion, setConfirmarActualizacion] = useState(false)
  const [vinculo, setVinculo] = useState<string | null>(null)
  const [fichaAdulto, setFichaAdulto] = useState<string | null>(null)
  const listado = ruta + (historial ? '/resueltas' : '') + '?pagina=' + pagina
  const [datos, setDatos] = useState<Pagina | null>(null)
  const [foco, setFoco] = useState<Solicitud | null>(null)
  const [estudiantes, setEstudiantes] = useState<Estudiante[] | null>(null)
  const [anio, cambiarAnio] = useState(2026)
  const [error, setError] = useState('')
  const [aviso, setAviso] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const puedeAbrirExpediente = sesion.rol !== 'ADMINISTRADOR'

  useEffect(() => {
    let activo = true
    const consultar = () => void erp<Pagina>(listado, sesion)
      .then(d => { if (activo) setDatos(d) })
      .catch(e => { if (activo) setError(e.message) })
    consultar()
    const reloj = window.setInterval(consultar, 15000)
    return () => { activo = false; window.clearInterval(reloj) }
  }, [sesion, listado])

  async function abrir(solicitud: Solicitud) {
    setOcupado(true); setError(''); setAviso(''); setVinculo(null); setConfirmarActualizacion(false)
    try {
      const detalle = await erp<Estudiante[]>(ruta + '/' + solicitud.id, sesion)
      setFoco(solicitud); setEstudiantes(detalle); cambiarAnio(solicitud.anio)
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  const elegibleEnAnio = (e: Estudiante) => e.elegible && (anio === 2026 || /^[0-9]{8}$/.test(e.dni))
  const actualizar = foco?.anio === 2026
    ? estudiantes?.filter(e => elegibleEnAnio(e) && e.previamenteActivada) ?? [] : []

  async function resolver(aprobar: boolean, actualizaciones?: string[]) {
    if (!foco || ocupado) return
    setOcupado(true); setError('')
    try {
      const resultados = await erp<Record<string,string>>(ruta + '/' + foco.id, sesion, 'PUT', { aprobar, anio, actualizaciones })
      window.dispatchEvent(new Event(solicitudesAccesoActualizadas))
      const resumen = Object.values(resultados).map(estado => textos[estado] ?? estado)
      setAviso(resumen.join(' · '))
      setFoco(null); setEstudiantes(null); setConfirmarActualizacion(false)
      setDatos(await erp<Pagina>(listado, sesion))
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  async function abrirVinculo(estudiante: string) {
    if (!foco) return
    setOcupado(true); setError(''); setAviso('')
    try {
      const adulto = await erp<{ ficha: string | null }>(ruta + '/' + foco.id + '/apoderado', sesion)
      setFichaAdulto(adulto.ficha)
      setVinculo(estudiante)
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  async function guardarVinculo(form: HTMLFormElement) {
    if (!foco || !vinculo || ocupado) return
    const datos = new FormData(form)
    setOcupado(true); setError('')
    try {
      await erp(ruta + '/' + foco.id + '/apoderamiento', sesion, 'POST', {
        ...Object.fromEntries(datos), estudiante: vinculo, verificado: datos.has('verificado'),
      })
      setVinculo(null)
      setAviso('Apoderamiento vigente registrado en Personas.')
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  return <div className="pagina per-pagina">
    <div>
      {foco && estudiantes
        ? <button className="per-secundario" type="button" disabled={ocupado} onClick={() => {
          setFoco(null); setEstudiantes(null); setError(''); setConfirmarActualizacion(false)
        }}>← Volver a solicitudes</button>
        : <Link className="per-secundario" to={sesion.rol === 'ADMINISTRADOR' ? '/administracion/cuentas' : '/'}>
          {sesion.rol === 'ADMINISTRADOR' ? '← Volver a cuentas' : '← Volver a Inicio'}
        </Link>}
    </div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {aviso && <p className="per-aviso exito" role="status">{aviso}</p>}
    {foco && estudiantes ? <>
      <section className="per-panel">
        <header className="per-panel-cabecera"><h3>Revisión de la solicitud</h3></header>
        <div className="per-dos-columnas">
          <dl className="per-datos">
            <dt>Apoderado declarado</dt><dd>{foco.apoderado_nombre}</dd>
            <dt>DNI declarado</dt><dd>{foco.apoderado_dni}</dd>
            <dt>Recepción</dt><dd>{new Date(foco.recibido).toLocaleString('es-PE')}</dd>
          </dl>
          <div>
            <label className="per-campo">Año de la solicitud
              <select value={anio} disabled={ocupado} onChange={e => { cambiarAnio(Number(e.target.value)); setConfirmarActualizacion(false) }}>
                <option value={2026}>2026</option><option value={2027}>2027</option>
              </select>
            </label>
            <p className="per-texto">Verifica la identidad y el vínculo familiar con una fuente institucional antes de aprobar.</p>
            {foco.recordatorio && <p className="per-aviso">Recordatorio de atención 2026</p>}
          </div>
        </div>
      </section>
      <section className="per-panel">
        <header className="per-panel-cabecera"><h3>Estudiantes declarados</h3><span>{estudiantes.length}</span></header>
        <div role="list">{estudiantes.map(e => <article className="per-ficha-grupo" key={e.dni} role="listitem">
          <div className="per-ficha-grupo-cabecera"><h4>{e.declarado}</h4>
            {e.elegible ? <span className="per-chip">Acceso documental elegible</span> : <span className="per-texto">Requiere orientación o revisión</span>}
          </div>
          <dl className="per-datos">
            <dt>Identificador</dt><dd>{e.dni}</dd>
            <dt>Coincidencia</dt><dd>{textos[e.coincidencia]}</dd>
            {e.ficha && <><dt>Ficha institucional</dt><dd>{puedeAbrirExpediente
              ? <Link className="per-volver" to={'/personas/' + e.ficha.id}>{e.ficha.nombre}</Link> : e.ficha.nombre}</dd></>}
            <dt>Matrículas</dt><dd>{e.matriculas.length ? e.matriculas.map((m, i) => <span key={m.id}>
              {i > 0 && ' · '}{puedeAbrirExpediente
                ? <Link className="per-volver" to={'/matriculas/' + m.id}>{m.anio} {m.estado}</Link> : `${m.anio} ${m.estado}`}
            </span>) : 'Sin matrícula 2026/2027'}</dd>
            <dt>Documentos 2026</dt><dd>{e.libretas2026 ? `Libretas publicadas: ${e.libretas2026}` : 'Pendiente o sin publicación'}</dd>
            <dt>Cuenta</dt><dd>{textos[e.cuenta]}</dd>
            {!historial && foco.anio === 2026 && elegibleEnAnio(e) &&
              <><dt>Tipo de aprobación</dt><dd>{e.previamenteActivada ? 'Cuenta previamente activada' : 'Pendiente de primera activación'}</dd></>}
            {historial && <><dt>Resultado</dt><dd>{textos[e.estado]}</dd></>}
          </dl>
          {historial && puedeAbrirExpediente && e.ficha && ['HABILITADA', 'PERSONALIZADA'].includes(e.estado) &&
            <button className="per-secundario" type="button" disabled={ocupado}
              onClick={() => void abrirVinculo(e.dni)}>Registrar apoderamiento</button>}
          {vinculo === e.dni && <form onSubmit={evento => { evento.preventDefault(); void guardarVinculo(evento.currentTarget) }}>
            <fieldset disabled={ocupado}>
              <legend>Apoderamiento de {foco.apoderado_nombre}</legend>
              {fichaAdulto ? <p><Link to={'/personas/' + fichaAdulto}>Revisar ficha y teléfono en Personas</Link></p>
                : <div className="per-dos-columnas">
                  <label className="per-campo">Nombres verificados<input name="nombres" required /></label>
                  <label className="per-campo">Apellidos verificados<input name="apellidos" required /></label>
                  <label className="per-campo">Teléfono del apoderado<input name="telefono" type="tel" required /></label>
                </div>}
              <label className="per-campo">Parentesco verificado
                <input name="parentesco" />
              </label>
              <p className="per-texto">Para una autorización sin parentesco, deja vacío el parentesco y completa el sustento.</p>
              <div className="per-dos-columnas">
                <label className="per-campo">Persona que autorizó<input name="autorizador" /></label>
                <label className="per-campo">Medio de verificación<input name="medio" /></label>
                <label className="per-campo">Referencia del sustento<input name="referencia" /></label>
              </div>
              <label><input name="verificado" type="checkbox" required /> Verifiqué la identidad y el vínculo con una fuente institucional.</label>
              <div className="per-acciones">
                <button type="button" className="per-secundario" onClick={() => setVinculo(null)}>Cancelar</button>
                <button type="submit" className="boton-principal">Guardar apoderamiento</button>
              </div>
            </fieldset>
          </form>}
        </article>)}</div>
        {!historial && <div className="per-acciones">
          <button className="per-secundario" type="button" disabled={ocupado} onClick={() => void resolver(false)}>Rechazar</button>
          <button className="boton-principal" type="button" disabled={ocupado || !estudiantes.some(elegibleEnAnio)}
            onClick={() => actualizar.length ? setConfirmarActualizacion(true) : void resolver(true)}>Aprobar tras validación</button>
        </div>}
        {confirmarActualizacion && <section className="per-aviso" aria-label="Confirmar actualización de contraseña">
          <p>Estos estudiantes ya tienen acceso o una solicitud aprobada. Al confirmar, se sustituirá su contraseña por la elegida en esta solicitud.</p>
          <ul>{actualizar.map(e => <li key={e.dni}>{e.ficha?.nombre ?? e.declarado}</li>)}</ul>
          <div className="per-acciones">
            <button className="per-secundario" type="button" disabled={ocupado}
              onClick={() => setConfirmarActualizacion(false)}>Cancelar</button>
            <button className="boton-principal" type="button" disabled={ocupado || actualizar.length === 0}
              onClick={() => void resolver(true, actualizar.map(e => e.dni))}>Aprobar y actualizar contraseña</button>
          </div>
        </section>}
      </section>
    </> : <section className="per-panel">
      <header className="per-panel-cabecera"><h3>{historial ? "Solicitudes aprobadas" : "Solicitudes pendientes"}</h3><span>{datos ? datos.total : 'Consultando…'}</span></header>
      <button type="button" className="per-secundario" disabled={ocupado} onClick={() => {
        setHistorial(!historial); cambiarPagina(0); setDatos(null); setError('')
      }}>{historial ? 'Ver pendientes' : 'Ver aprobadas'}</button>
      {datos?.solicitudes.length === 0 && <p className="per-vacio" role="status">No hay solicitudes en esta página.</p>}
      <div role="list">{datos?.solicitudes.map(s => <div className="per-fila" role="listitem" key={s.id}>
        <div><strong>{s.apoderado_nombre}</strong>
          <small>Estudiantes {s.anio} · {new Date(s.recibido).toLocaleString('es-PE')}</small>
          {s.recordatorio && <small className="per-aviso">Recordatorio de atención 2026</small>}
        </div>
        <button type="button" disabled={ocupado} aria-label={`Revisar ${s.apoderado_nombre}`}
          onClick={() => void abrir(s)}>Revisar →</button>
      </div>)}</div>
      {datos && datos.total > 25 && <div className="per-paginacion">
        <button type="button" disabled={pagina === 0} onClick={() => cambiarPagina(p => p - 1)}>Anterior</button>
        <span>Página {pagina + 1}</span>
        <button type="button" disabled={(pagina + 1) * 25 >= datos.total} onClick={() => cambiarPagina(p => p + 1)}>Siguiente</button>
      </div>}
    </section>}
  </div>
}

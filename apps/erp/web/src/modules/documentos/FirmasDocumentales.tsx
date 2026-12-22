import { useEffect, useState, type FormEvent } from 'react'
import { erp, tokenCsrf } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

const base = '/documentos/firmas'
const anioActual = new Date().getFullYear()
const tipos: Record<string, string> = { FIRMA: 'Firma', SELLO: 'Sello', COMBINADA: 'Firma y sello en una imagen' }
const nivelTexto = (nivel: string) => nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria'
type Identidad = { origen: string; referencia: string | null; nombre: string }
type Titular = Identidad & { id: string }
type Firma = { id: string; tipo: string; etiqueta: string }
type Version = { id: string; numero: number; desde: string; hasta: string | null }
type Tutoria = { id: string; titularId: string; anio: number; nivel: string; grado: number; seccion: string; desde: string; hasta: string }
type Referencia = { tutorId: string; nombre: string; nivel: string; grado: number; seccion: string }
type TutorPlaneado = { tutorias: Tutoria[]; referenciaSiagie: Referencia[] }
type Autorizacion = {
  id: string; tipoDocumental: string; funcion: string; tutoriaId: string | null; anio: number
  desde: string; hasta: string; sustento: string; revocadoEn: string | null; motivoRevocacion: string | null
  nivel: string | null; grado: number | null; seccion: string | null
}
type Operar = (fn: () => Promise<void>) => Promise<void>

function usarConsulta<T>(ruta: string | null, sesion: Sesion, revision = 0) {
  const [resultado, setResultado] = useState<{ ruta: string; datos?: T; error?: string }>()
  useEffect(() => {
    if (!ruta) return
    let vigente = true
    void erp<T>(base + ruta, sesion)
      .then(datos => { if (vigente) setResultado({ ruta, datos }) })
      .catch(error => { if (vigente) setResultado({ ruta, error: String(error.message ?? error) }) })
    return () => { vigente = false }
  }, [ruta, sesion, revision])
  return resultado?.ruta === ruta ? resultado : undefined
}

function ErrorConsulta({ mensaje }: { mensaje?: string }) {
  return mensaje ? <p className="per-aviso" role="alert">{mensaje}</p> : null
}

function BuscarIdentidad({ sesion, aceptar, permitirPendiente, ocupado }: {
  sesion: Sesion; aceptar: (i: Identidad | { origen: 'INSTITUCIONAL' }) => void; permitirPendiente: boolean; ocupado: boolean
}) {
  const [buscar, setBuscar] = useState('')
  const [termino, setTermino] = useState('')
  const [elegida, setElegida] = useState<Identidad>()
  const [modo, setModo] = useState('FICHA')
  const [pendiente, setPendiente] = useState('')
  const institucional = permitirPendiente && sesion.rol === 'DIRECCION' && modo === 'INSTITUCIONAL'
  const consulta = usarConsulta<Identidad[]>(modo === 'FICHA' && termino.length >= 2 && !elegida
    ? '/identidades?' + new URLSearchParams({ buscar: termino }) : null, sesion)
  useEffect(() => {
    const reloj = window.setTimeout(() => setTermino(buscar.trim()), 250)
    return () => window.clearTimeout(reloj)
  }, [buscar])
  function guardar(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    if (institucional) aceptar({ origen: 'INSTITUCIONAL' })
    else if (modo === 'PENDIENTE' && pendiente.trim()) aceptar({ origen: modo, referencia: null, nombre: pendiente.trim() })
    else if (modo === 'FICHA' && elegida) aceptar(elegida)
  }
  return <form onSubmit={guardar} className="doc-formulario">
    {permitirPendiente && <label className="per-campo">Tipo de titular
      <select value={modo} onChange={e => setModo(e.target.value)}>
        <option value="FICHA">Persona o tutor provisional del ERP</option>
        <option value="PENDIENTE">Pendiente de conciliación</option>
        {sesion.rol === 'DIRECCION' && <option value="INSTITUCIONAL">Dirección institucional</option>}
      </select>
    </label>}
    {modo === 'PENDIENTE' ? <label className="per-campo">Nombre para conciliar
      <input required maxLength={160} value={pendiente} onChange={e => setPendiente(e.target.value)} />
    </label> : modo === 'FICHA' && <>
      <label className="per-campo">Buscar ficha por nombre o apellido
        <input value={buscar} maxLength={120} onChange={e => { setBuscar(e.target.value); setElegida(undefined) }} />
      </label>
      <ErrorConsulta mensaje={consulta?.error} />
      {consulta?.datos?.length === 0 && <p className="per-texto">Sin coincidencias.</p>}
      {consulta?.datos?.map(i => <div className="per-fila" key={i.origen + i.referencia}>
        <span>{i.nombre}{i.origen === 'PROVISIONAL' && ' · Tutor provisional'}</span>
        <button type="button" onClick={() => { setElegida(i); setBuscar(i.nombre) }}>Seleccionar ficha</button>
      </div>)}
      {elegida && <p className="per-texto" role="status">Ficha seleccionada · {elegida.nombre}</p>}
    </>}
    <div className="per-acciones"><button className="boton-principal" disabled={ocupado || (!institucional && (modo === 'FICHA' ? !elegida : !pendiente.trim()))}>
      {permitirPendiente ? 'Registrar titular' : 'Confirmar conciliación'}
    </button></div>
  </form>
}

async function cargarImagen(ruta: string, formulario: FormData) {
  if (!formulario.get('hasta')) formulario.delete('hasta')
  const respuesta = await fetch('/api/erp/v1' + base + ruta, {
    method: 'POST', credentials: 'same-origin', headers: { 'X-XSRF-TOKEN': tokenCsrf() }, body: formulario,
  })
  if (!respuesta.ok) {
    const error = await respuesta.json().catch(() => null) as { mensaje?: string } | null
    throw new Error(error?.mensaje ?? 'No se pudo registrar la imagen (' + respuesta.status + ').')
  }
  return await respuesta.json() as { firmaId?: string }
}

function FormularioImagen({ nueva, guardar, ocupado }: { nueva: boolean; guardar: (d: FormData) => void; ocupado: boolean }) {
  return <form className="doc-formulario" onSubmit={e => { e.preventDefault(); guardar(new FormData(e.currentTarget)) }}>
    <div className="per-formulario">
      {nueva && <>
        <label className="per-campo">Tipo de imagen<select name="tipo">{Object.entries(tipos).map(([k,v]) => <option key={k} value={k}>{v}</option>)}</select></label>
        <label className="per-campo">Etiqueta de la serie<input name="etiqueta" required maxLength={100} /></label>
      </>}
      <label className="per-campo">Vigente desde<input name="desde" type="date" required /></label>
      <label className="per-campo">Vigente hasta<input name="hasta" type="date" /></label>
      <label className="per-campo">PNG transparente<input name="archivo" type="file" accept=".png,image/png" required /></label>
    </div>
    <p className="per-texto">Hasta 4 MiB y 2048 × 2048 píxeles. La versión se conserva en almacenamiento privado.</p>
    <div className="per-acciones"><button className="boton-principal" disabled={ocupado}>{nueva ? 'Registrar imagen' : 'Guardar nueva versión'}</button></div>
  </form>
}

function Autorizaciones({ sesion, titular, version, revision, operar, ocupado }: {
  sesion: Sesion; titular: Titular; version: Version; revision: number; operar: Operar; ocupado: boolean
}) {
  const direccion = sesion.rol === 'DIRECCION'
  const puedeAutorizar = titular.origen !== 'PENDIENTE' &&
    (direccion || (sesion.rol === 'COORDINACION' && titular.origen !== 'INSTITUCIONAL'))
  const [anio, setAnio] = useState(Number(version.desde.slice(0,4)))
  const [funcion, setFuncion] = useState(direccion ? 'DIRECCION' : 'TUTORIA')
  const [revocar, setRevocar] = useState<string>()
  const consulta = usarConsulta<Autorizacion[]>('/versiones/' + version.id + '/autorizaciones', sesion, revision)
  const tutorias = usarConsulta<TutorPlaneado>(puedeAutorizar && funcion === 'TUTORIA' && anio >= 2000 && anio <= 2100
    ? '/tutorias?anio=' + anio : null, sesion, revision)
  const opciones = tutorias?.datos?.tutorias.filter(t => t.titularId === titular.id) ?? []
  function autorizar(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const d = new FormData(e.currentTarget)
    void operar(async () => {
      await erp(base + '/versiones/' + version.id + '/autorizaciones', sesion, 'POST', {
        tipoDocumental: String(d.get('tipoDocumental')).trim().toUpperCase(), funcion, anio,
        tutoriaId: funcion === 'TUTORIA' ? d.get('tutoriaId') : null, desde: d.get('desde'),
        hasta: d.get('hasta'), sustento: d.get('sustento'),
      })
    })
  }
  return <div className="per-ficha-grupo">
    <h4>Autorización de uso</h4>
    <ErrorConsulta mensaje={consulta?.error} />
    {consulta?.datos?.length === 0 && <p className="per-texto">Todavía no hay autorizaciones para esta versión.</p>}
    {consulta?.datos?.map(a => <div key={a.id} className="per-ficha-grupo">
      <div className="per-fila">
        <div><strong>{a.tipoDocumental} · {a.funcion === 'TUTORIA' ? 'Tutoría' : 'Dirección'} · {a.anio}</strong>
          <small>{a.revocadoEn ? 'Revocada' : 'Autorización registrada'} · {a.desde} a {a.hasta}</small>
          {a.nivel && <small>{nivelTexto(a.nivel)} · {a.grado}.º · {a.seccion || 'Todas las secciones'}</small>}
          <small>{a.sustento}</small>{a.motivoRevocacion && <small>{a.motivoRevocacion}</small>}
        </div>
        {direccion && !a.revocadoEn && <button type="button" onClick={() => setRevocar(a.id)}>Revocar</button>}
      </div>
      {revocar === a.id && <form className="doc-formulario" onSubmit={e => {
        e.preventDefault()
        const motivo = new FormData(e.currentTarget).get('motivo')
        void operar(async () => { await erp(base + '/autorizaciones/' + a.id + '/revocar', sesion, 'POST', { motivo }); setRevocar(undefined) })
      }}>
        <label className="per-campo">Motivo de revocación<input name="motivo" required maxLength={500} /></label>
        <div className="per-acciones">
          <button type="button" onClick={() => setRevocar(undefined)}>Cancelar</button>
          <button className="boton-principal" disabled={ocupado}>Confirmar revocación</button>
        </div>
      </form>}
    </div>)}
    {titular.origen === 'PENDIENTE' && <p className="per-texto">Concilia el titular para habilitar la autorización de uso.</p>}
    {puedeAutorizar && <form className="doc-formulario" onSubmit={autorizar}>
      <div className="per-formulario">
        <label className="per-campo">Tipo documental<input name="tipoDocumental" defaultValue="LIBRETA_SIAGIE" readOnly={!direccion} required maxLength={50} /></label>
        <label className="per-campo">Función<select value={funcion} onChange={e => setFuncion(e.target.value)}>
          {direccion && <option value="DIRECCION">Dirección</option>}
          {titular.origen !== 'INSTITUCIONAL' && <option value="TUTORIA">Tutoría</option>}
        </select></label>
        <label className="per-campo">Año de autorización<input type="number" required min={2000} max={2100} value={anio || ''} onChange={e => setAnio(Number(e.target.value))} /></label>
        {funcion === 'TUTORIA' && <label className="per-campo">Tutoría autorizada<select key={anio} name="tutoriaId" required defaultValue="">
          <option value="">Selecciona la tutoría</option>{opciones.map(t => <option key={t.id} value={t.id}>{nivelTexto(t.nivel)} · {t.grado}.º {t.seccion || 'Todas'} · {t.desde} a {t.hasta}</option>)}
        </select></label>}
        <label className="per-campo">Autorizar desde<input name="desde" type="date" required /></label>
        <label className="per-campo">Autorizar hasta<input name="hasta" type="date" required /></label>
      </div>
      <ErrorConsulta mensaje={tutorias?.error} />
      <label className="per-campo">Sustento de autorización<textarea name="sustento" required maxLength={500} /></label>
      <div className="per-acciones"><button className="boton-principal" disabled={ocupado}>Autorizar uso de esta versión</button></div>
    </form>}
  </div>
}

function Imagenes({ sesion, titular, revision, operar, ocupado }: {
  sesion: Sesion; titular: Titular; revision: number; operar: Operar; ocupado: boolean
}) {
  const [firma, setFirma] = useState('')
  const [versionId, setVersionId] = useState('')
  const [vista, setVista] = useState(false)
  const [formulario, setFormulario] = useState<'nueva' | 'version' | 'renombrar'>()
  const imagenes = usarConsulta<Firma[]>('/titulares/' + titular.id + '/imagenes', sesion, revision)
  const versiones = usarConsulta<Version[]>(firma ? '/imagenes/' + firma + '/versiones' : null, sesion, revision)
  const serie = imagenes?.datos?.find(i => i.id === firma)
  const version = versiones?.datos?.find(v => v.id === versionId)
  return <section className="per-panel">
    <div className="per-panel-cabecera"><h3>Imágenes del titular</h3></div>
    <ErrorConsulta mensaje={imagenes?.error || versiones?.error} />
    {imagenes?.datos?.length === 0 && <p className="per-texto">El titular todavía no tiene imágenes registradas.</p>}
    <label className="per-campo">Serie de imagen<select value={firma} onChange={e => {
      setFirma(e.target.value); setVersionId(''); setVista(false); setFormulario(undefined)
    }}><option value="">Seleccionar serie</option>{imagenes?.datos?.map(i =>
      <option key={i.id} value={i.id}>{tipos[i.tipo]} · {i.etiqueta}</option>)}</select></label>
    <div className="per-acciones">
      <button type="button" onClick={() => setFormulario('nueva')}>Registrar imagen</button>
      {serie && <><button type="button" onClick={() => setFormulario('version')}>Agregar versión</button>
        <button type="button" onClick={() => setFormulario('renombrar')}>Renombrar serie</button></>}
    </div>
    {(formulario === 'nueva' || formulario === 'version') && <FormularioImagen key={formulario} nueva={formulario === 'nueva'}
      ocupado={ocupado} guardar={datos => void operar(async () => {
        const destino = formulario === 'nueva' ? '/titulares/' + titular.id + '/imagenes' : '/imagenes/' + firma + '/versiones'
        const resultado = await cargarImagen(destino,datos)
        if (resultado.firmaId) { setFirma(resultado.firmaId); setVersionId(''); setVista(false) }
        setFormulario(undefined)
      })} />}
    {formulario === 'renombrar' && serie && <form className="doc-formulario" onSubmit={e => {
      e.preventDefault()
      const etiqueta = new FormData(e.currentTarget).get('etiqueta')
      void operar(async () => { await erp(base + '/imagenes/' + firma, sesion, 'PUT', { etiqueta }); setFormulario(undefined) })
    }}><label className="per-campo">Nueva etiqueta<input name="etiqueta" defaultValue={serie.etiqueta} required maxLength={100} /></label>
      <div className="per-acciones"><button className="boton-principal" disabled={ocupado}>Guardar etiqueta</button></div>
    </form>}
    {versiones?.datos && <div className="per-ficha-grupo">
      <label className="per-campo">Versiones conservadas<select value={versionId} onChange={e => { setVersionId(e.target.value); setVista(false) }}>
        <option value="">Seleccionar versión</option>
        {versiones.datos.map(v => <option key={v.id} value={v.id}>Versión {v.numero} · {v.desde} a {v.hasta ?? 'vigencia abierta'}</option>)}
      </select></label>
      {version && <>
        <button className="per-secundario" type="button" aria-expanded={vista} onClick={() => setVista(!vista)}>{vista ? 'Ocultar imagen' : 'Ver imagen privada'}</button>
        {vista && <img className="doc-imagen-privada" src={'/api/erp/v1' + base + '/versiones/' + version.id + '/imagen'} alt={'Imagen registrada, versión ' + version.numero} />}
        <Autorizaciones key={version.id} {...{ sesion, titular, version, revision, operar, ocupado }} />
      </>}
    </div>}
  </section>
}

function Tutorias({ sesion, titulares, revision, operar, ocupado }: {
  sesion: Sesion; titulares: Titular[]; revision: number; operar: Operar; ocupado: boolean
}) {
  const [anio, setAnio] = useState(anioActual)
  const [relevo, setRelevo] = useState<string>()
  const consulta = usarConsulta<TutorPlaneado>(anio >= 2000 && anio <= 2100 ? '/tutorias?anio=' + anio : null, sesion, revision)
  const titularesTutoria = titulares.filter(p => p.origen !== 'INSTITUCIONAL')
  const etiqueta = (p: Titular) => p.nombre + (p.origen === 'PENDIENTE' ? ' · Pendiente de conciliación' : '')
  function asignar(e: FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form = e.currentTarget
    const d = new FormData(form)
    void operar(async () => {
      await erp(base + '/tutorias', sesion, 'POST', {
        anio, titularId: d.get('titularId'), nivel: d.get('nivel'), grado: Number(d.get('grado')),
        seccion: d.get('seccion'), desde: d.get('desde'), hasta: d.get('hasta'),
      })
      form.reset()
    })
  }
  return <section className="per-panel">
    <div className="per-panel-cabecera"><h3>Tutorías documentales</h3></div>
    <label className="per-campo">Año de tutoría<input type="number" value={anio || ''} min={2000} max={2100}
      onChange={e => { setAnio(Number(e.target.value)); setRelevo(undefined) }} /></label>
    <ErrorConsulta mensaje={consulta?.error} />
    {consulta?.datos && <>
      {consulta.datos.tutorias.length === 0 && <p className="per-texto">Todavía no hay tutorías documentales para este año.</p>}
      {consulta.datos.tutorias.map(t => <div key={t.id} className="per-ficha-grupo">
        <div className="per-fila"><div>
          <strong>{nivelTexto(t.nivel)} · {t.grado}.º · {t.seccion || 'Todas las secciones'}</strong>
          <small>{titulares.find(p => p.id === t.titularId)?.nombre} · {t.desde} a {t.hasta}</small>
        </div><button type="button" onClick={() => setRelevo(t.id)}>Registrar relevo</button></div>
        {relevo === t.id && <form className="doc-formulario" onSubmit={e => {
          e.preventDefault()
          const d = new FormData(e.currentTarget)
          void operar(async () => {
            await erp(base + '/tutorias/' + t.id + '/relevo', sesion, 'POST', { titularId: d.get('titularId'), desde: d.get('desde') })
            setRelevo(undefined)
          })
        }}>
          <div className="per-formulario">
            <label className="per-campo">Nuevo titular<select name="titularId" required defaultValue=""><option value="">Seleccionar</option>
              {titularesTutoria.filter(p => p.id !== t.titularId).map(p => <option key={p.id} value={p.id}>{etiqueta(p)}</option>)}</select></label>
            <label className="per-campo">Fecha del relevo<input name="desde" type="date" required max={t.hasta} /></label>
          </div>
          <div className="per-acciones"><button type="button" onClick={() => setRelevo(undefined)}>Cancelar</button>
            <button className="boton-principal" disabled={ocupado}>Confirmar relevo</button></div>
        </form>}
      </div>)}
      {consulta.datos.referenciaSiagie.length > 0 && <details className="per-ficha-grupo">
        <summary>Consultar tutorías de la incorporación SIAGIE</summary>
        {consulta.datos.referenciaSiagie.map(t => <p key={t.tutorId + t.nivel + t.grado + t.seccion} className="per-texto">
          {nivelTexto(t.nivel)} · {t.grado}.º {t.seccion} · {t.nombre}
        </p>)}
      </details>}
    </>}
    <form className="doc-formulario per-ficha-grupo" onSubmit={asignar}>
      <h4>Registrar tutoría</h4>
      <p className="per-texto">La sección vacía aplica al grado. Una tutoría de sección tiene prioridad.</p>
      <div className="per-formulario">
        <label className="per-campo">Titular de la tutoría<select name="titularId" required defaultValue=""><option value="">Seleccionar</option>
          {titularesTutoria.map(p => <option key={p.id} value={p.id}>{etiqueta(p)}</option>)}</select></label>
        <label className="per-campo">Nivel<select name="nivel"><option value="PRIMARIA">Primaria</option><option value="SECUNDARIA">Secundaria</option></select></label>
        <label className="per-campo">Grado<input name="grado" type="number" min={1} max={6} required /></label>
        <label className="per-campo">Sección<input name="seccion" placeholder="Todas si queda vacía" maxLength={6} /></label>
        <label className="per-campo">Inicio de tutoría<input name="desde" type="date" required /></label>
        <label className="per-campo">Fin de tutoría<input name="hasta" type="date" required /></label>
      </div>
      <div className="per-acciones"><button className="boton-principal" disabled={ocupado || !consulta?.datos || !titularesTutoria.length}>Guardar tutoría</button></div>
    </form>
  </section>
}

export function FirmasDocumentales({ sesion }: { sesion: Sesion }) {
  const [opcion, setOpcion] = useState<'imagenes' | 'tutorias'>('imagenes')
  const [revision, setRevision] = useState(0)
  const [id, setId] = useState('')
  const [formulario, setFormulario] = useState<'registrar' | 'conciliar'>()
  const [ocupado, setOcupado] = useState(false)
  const [error, setError] = useState('')
  const consulta = usarConsulta<Titular[]>('/titulares',sesion,revision)
  const titulares = consulta?.datos ?? []
  const titular = titulares.find(p => p.id === id)
  async function operar(fn: () => Promise<void>) {
    if (ocupado) return
    setOcupado(true); setError('')
    try { await fn(); setRevision(r => r + 1) }
    catch (e) { setError(e instanceof Error ? e.message : String(e)) }
    finally { setOcupado(false) }
  }
  function guardar(i: Identidad | { origen: 'INSTITUCIONAL' }) {
    void operar(async () => {
      const destino = formulario === 'conciliar' ? '/titulares/' + id + '/conciliar' : '/titulares'
      const registrado = await erp<Titular>(base + destino,sesion,'POST',i)
      setId(registrado.id); setFormulario(undefined)
    })
  }
  return <section className="per-pagina" aria-label="Firmas y sellos">
    <div className="erp-pagina-titulo"><h2>Firmas y sellos</h2></div>
    <ErrorConsulta mensaje={error || consulta?.error} />
    <nav className="doc-navegacion" aria-label="Registro de firmas">
      <button type="button" aria-pressed={opcion === 'imagenes'} onClick={() => setOpcion('imagenes')}>Titulares e imágenes</button>
      <button type="button" aria-pressed={opcion === 'tutorias'} onClick={() => setOpcion('tutorias')}>Tutorías</button>
    </nav>
    {opcion === 'imagenes' ? <>
      <section className="per-panel">
        <div className="per-panel-cabecera"><h3>Titular documental</h3></div>
        <label className="per-campo">Titular registrado<select value={id} onChange={e => { setId(e.target.value); setFormulario(undefined) }}>
          <option value="">Seleccionar titular</option>{titulares.map(p => <option key={p.id} value={p.id}>
            {p.nombre}{p.origen === 'PENDIENTE' ? ' · Pendiente de conciliación' : p.origen === 'PROVISIONAL' ? ' · Tutor provisional' : ''}
          </option>)}</select></label>
        <div className="per-acciones">
          <button type="button" onClick={() => setFormulario('registrar')}>Nuevo titular</button>
          {titular?.origen === 'PENDIENTE' && <button type="button" onClick={() => setFormulario('conciliar')}>Conciliar titular</button>}
        </div>
        {formulario && <BuscarIdentidad key={formulario} aceptar={guardar} permitirPendiente={formulario === 'registrar'} {...{ sesion, ocupado }} />}
      </section>
      {titular && <Imagenes key={titular.id} {...{ sesion, titular, revision, operar, ocupado }} />}
    </> : <Tutorias {...{ sesion, titulares, revision, operar, ocupado }} />}
  </section>
}

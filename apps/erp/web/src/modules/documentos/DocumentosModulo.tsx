import CertificadosTalleres from './CertificadosTalleres'
import { CertificadosTrabajo } from './CertificadosTrabajo'
import { Fragment, useEffect, useRef, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { erp, tokenCsrf } from '../../shared/api/erp'
import { gestionaErp, type Sesion } from '../../shared/api/sesion'
import { FirmasDocumentales } from './FirmasDocumentales'
import { CamposCarga, DetalleProceso, ResumenProceso, estadoLibreta, opcionesLote, useAvances, useTutoriasPendientes } from './ProcesamientoSiagie'
import './documentos.css'

const ruta = '/documentos/siagie/lotes'
const maximo = 50
const limiteBytes = 10_000_000

type Zona = {
  pagina: number; rotacion: number; x: number; y: number
  anchoPagina: number; altoPagina: number; ancho: number; alto: number; estado: string
}
type Diagnostico = {
  codigo?: string
  pdf?: {
    datos: Record<string, string | number | null>
    paginas: number; tutor: Zona[]; direccion: Zona[]; firmaDigital: boolean
  }
  conciliacion?: Record<string, { estado: string }>
  posibleDuplicadoDocumental?: boolean
  metadatosIncompletos?: boolean
}
type Archivo = { posicion: number; estado: string; diagnostico: Diagnostico | null }
type Resumen = { id: string; cantidad: number; estado: string; creadoEn: string }
type Lote = Omit<Resumen, 'creadoEn'> & { terminados: number; archivos: Archivo[]; modoPublicacion?: string }
type Configuracion = { habilitado: boolean }
type Incorporacion = {
  posicion: number; estado: 'INCORPORADO' | 'REVISION'; motivo: string | null
  cuentaEstudiante: string | null; cuentaTutor: string | null
  vinculos?: {
    estudianteId: string; matriculaId: string; estadoMatricula: string; nivel: string; grado: number; seccion: string
    tutor: { id: string; personaId: string | null; nombre: string; tutoriaRegistrada: boolean } | null
  }
}

const estadoCuenta: Record<string, string> = {
  PENDIENTE_NO_CONECTADO: 'Pendiente en Identidad', PROCESANDO: 'En proceso',
  CONFIRMADA: 'Confirmada por Identidad', ERROR: 'Pendiente de reintento',
  INTERVENCION: 'Requiere revisión en Identidad',
}
const esCandidato = (a: Archivo) => ['REVISION', 'DIAGNOSTICADO'].includes(a.estado)
  && Number(a.diagnostico?.pdf?.datos.anio) === 2026

const estados: Record<string, string> = {
  RECIBIENDO: 'Recibiendo archivos', PROCESANDO: 'Procesando', TERMINADO: 'Terminado', VENCIDO: 'Vencido',
  ESPERANDO: 'Por cargar', PENDIENTE: 'Recibido', DIAGNOSTICADO: 'Diagnosticado',
  REVISION: 'Requiere revisión', DUPLICADO: 'Duplicado', ERROR: 'Rechazado',
  COINCIDE: 'Coincide', FALTANTE: 'No encontrado', DATOS_INSUFICIENTES: 'Datos insuficientes',
  CONFLICTO_DNI: 'El DNI tiene referencias incompatibles', CONFLICTO_NOMBRE: 'El nombre no coincide con el DNI',
  IDENTIDAD_O_CONDICION_NO_VIGENTE: 'Identificación o condición no vigente',
  HOMONIMOS: 'Hay homónimos', CANDIDATO_POR_NOMBRE: 'Candidato por nombre, requiere verificación',
  COINCIDENCIA_MULTIPLE: 'Hay varias coincidencias', CONFLICTO_SECCION: 'La sección no coincide',
  MATRICULA_RETIRADA: 'Matrícula retirada', CANDIDATA: 'Zona candidata',
  ESPACIO_LIMITADO: 'Espacio limitado', LINEAS_AMBIGUAS: 'Líneas ambiguas',
  LINEA_NO_LOCALIZADA: 'Línea no localizada',
  HASH_REPETIDO: 'El contenido coincide con un PDF ya diagnosticado',
  FORMATO_INVALIDO: 'El archivo no tiene cabecera PDF válida',
  TAMANO_INVALIDO: 'El archivo está vacío o supera 10 MB',
  PDF_NO_PROCESABLE: 'PDF ilegible, sin texto o fuera de los límites de diagnóstico',
  INTEGRIDAD_ORIGINAL: 'El original no supera la verificación de integridad',
  ALMACENAMIENTO_NO_DISPONIBLE: 'Almacenamiento privado no disponible',
  INTERRUMPIDO: 'Se agotaron los intentos de procesamiento',
}
const campos = [
  ['anio', 'Año'], ['nivel', 'Nivel'], ['grado', 'Grado'], ['seccion', 'Sección'],
  ['estudiante', 'Estudiante'], ['dni', 'DNI'], ['codigoSiagie', 'Código SIAGIE'], ['tutor', 'Docente o tutor'],
  ['institucion', 'Institución'], ['codigoModular', 'Código modular'], ['dre', 'DRE'], ['ugel', 'UGEL'],
  ['emision', 'Emisión'], ['version', 'Versión SIAGIE'],
]
const conciliaciones = [
  ['estudiante', 'Estudiante'], ['docente', 'Docente'], ['seccion', 'Sección'], ['matricula', 'Matrícula'],
]
const etiqueta = (estado: string) => estados[estado] ?? estado

async function subir(id: string, posicion: number, archivo: File) {
  const cuerpo = archivo.size > limiteBytes ? archivo.slice(0, limiteBytes + 1) : archivo
  const respuesta = await fetch('/api/erp/v1' + ruta + '/' + id + '/archivos/' + posicion, {
    method: 'PUT', credentials: 'same-origin',
    headers: { 'Content-Type': 'application/octet-stream', 'X-XSRF-TOKEN': tokenCsrf() },
    body: cuerpo,
  })
  if (!respuesta.ok) throw new Error('No se pudo recibir el PDF ' + posicion + ' (' + respuesta.status + ').')
}

function EstadoIncorporacion() {
  return <div className="doc-incorporacion">
    <span className="per-chip">Incorporación completada</span>
  </div>
}

function Detalle({ archivo, incorporacion }: { archivo: Archivo; incorporacion?: Incorporacion }) {
  const titulo = useRef<HTMLHeadingElement>(null)
  useEffect(() => { titulo.current?.focus() }, [archivo.posicion])
  const diagnostico = archivo.diagnostico
  if (!diagnostico) return null
  const pdf = diagnostico.pdf
  const vinculos = incorporacion?.vinculos
  const tutor = vinculos?.tutor
  const conciliacionOriginal = <dl className="per-datos">{conciliaciones.map(([clave, nombre]) =>
    <Fragment key={clave}><dt>{nombre}</dt><dd>{etiqueta(diagnostico.conciliacion?.[clave]?.estado ?? 'DATOS_INSUFICIENTES')}</dd></Fragment>)}</dl>
  return <section className="per-panel" aria-labelledby="doc-detalle">
    <div className="per-panel-cabecera"><h3 id="doc-detalle" ref={titulo} tabIndex={-1}>Diagnóstico del PDF {archivo.posicion}</h3></div>
    {incorporacion && <EstadoIncorporacion />}
    {diagnostico.codigo && <p className="per-texto">{etiqueta(diagnostico.codigo)}</p>}
    {diagnostico.posibleDuplicadoDocumental && <p className="per-aviso">Posible duplicado documental con contenido diferente.</p>}
    {diagnostico.metadatosIncompletos && <p className="per-texto">Faltan metadatos para identificar el documento.</p>}
    {pdf && <div className="per-dos-columnas">
      <section>
        <h4>Datos extraídos</h4>
        <dl className="per-datos">{campos.map(([clave, nombre]) =>
          <Fragment key={clave}><dt>{nombre}</dt><dd>{pdf.datos[clave] ?? 'No detectado'}</dd></Fragment>)}</dl>
      </section>
      <section>
        {vinculos ? <>
          <h4>Registros vinculados</h4>
          <dl className="per-datos">
            <dt>Estudiante</dt><dd><Link className="per-volver" to={'/personas/' + vinculos.estudianteId}>Ver ficha del estudiante</Link></dd>
            <dt>Tutoría</dt><dd>{tutor ? <>
              <Link className="per-volver" to={tutor.personaId ? '/personas/' + tutor.personaId : '/personas/tutores-siagie/' + tutor.id}>{tutor.nombre}</Link>
              {!tutor.personaId && ' · Ficha provisional'}
              {tutor.tutoriaRegistrada && ' · Tutoría registrada'}
            </> : 'Pendiente de identificación'}</dd>
            <dt>Sección</dt><dd>{vinculos.nivel === 'PRIMARIA' ? 'Primaria' : 'Secundaria'} · {vinculos.grado}.º {vinculos.seccion}</dd>
            <dt>Matrícula</dt><dd><Link className="per-volver" to={'/matriculas/' + vinculos.matriculaId}>Ver expediente de matrícula</Link> · {vinculos.estadoMatricula}</dd>
          </dl>
          <details className="per-ficha-grupo">
            <summary>Ver conciliación anterior a la incorporación</summary>
            {conciliacionOriginal}
          </details>
        </> : <>
          <h4>Conciliación del diagnóstico</h4>
          {conciliacionOriginal}
        </>}
        <div className="per-ficha-grupo">
          <h4>Zonas de firma</h4>
          {pdf.firmaDigital && <p className="per-aviso">El PDF tiene una firma digital. Requiere revisión.</p>}
          {([['Docente o tutor', pdf.tutor], ['Dirección', pdf.direccion]] as const).map(([nombre, zonas]) =>
            <div key={nombre} className="per-fila">
              <div><strong>{nombre}</strong>
                {!zonas.length && <small>Rótulo no localizado</small>}
                {zonas.map((zona, i) => <small key={i}>
                  Página {zona.pagina} de {pdf.paginas} · {etiqueta(zona.estado)}
                  {zona.ancho > 0 && ' · ' + Math.round(zona.ancho) + ' × ' + Math.round(zona.alto) + ' pt'}
                  {zona.ancho > 0 && ' · Desde el borde superior izquierdo: ' + Math.round(zona.x) + ', ' + Math.round(zona.y) + ' pt'}
                </small>)}
              </div>
            </div>)}
        </div>
      </section>
    </div>}
  </section>
}

function LibretasSiagie({ sesion }: { sesion: Sesion }) {
  const [lote, setLote] = useState<Lote>()
  const [recientes, setRecientes] = useState<Resumen[]>([])
  const [archivos, setArchivos] = useState<File[]>([])
  const [seleccion, setSeleccion] = useState(0)
  const [detalle, setDetalle] = useState<number>()
  const [enviando, setEnviando] = useState<number>()
  const [ocupado, setOcupado] = useState(false)
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState('')
  const [configuracion, setConfiguracion] = useState<Configuracion>()
  const [incorporaciones, setIncorporaciones] = useState<Incorporacion[]>([])
  const [respuesta, setRespuesta] = useState<Incorporacion[]>([])
  const [aceptarTutor, setAceptarTutor] = useState(false)
  const pendientes = lote?.archivos.filter(a => a.estado === 'ESPERANDO') ?? []
  const loteId = lote?.id
  const estadoLote = lote?.estado
  const recibiendo = estadoLote === 'RECIBIENDO'
  const procesando = estadoLote === 'PROCESANDO'
  const automatizado = lote?.modoPublicacion != null
  const baseProceso = automatizado && loteId && estadoLote === 'TERMINADO' ? ruta + '/' + loteId + '/libretas' : undefined
  const proceso = useAvances(baseProceso, sesion)
  const tutorias = useTutoriasPendientes(baseProceso, sesion, proceso.datos?.avances)
  const requiereArchivos = !recibiendo || pendientes.length > 0
  const seleccionValida = recibiendo ? archivos.length === pendientes.length : archivos.length > 0 && archivos.length <= maximo

  useEffect(() => {
    let vigente = true
    async function restaurar() {
      try {
        const [activo, lista, config] = await Promise.all([
          erp<Lote | undefined>(ruta + '/activo', sesion),
          erp<Resumen[]>(ruta, sesion),
          erp<Configuracion>(ruta + '/configuracion-incorporacion', sesion),
        ])
        const id = lista[0]?.id
        const actual = activo ?? (id ? await erp<Lote>(ruta + '/' + id, sesion) : undefined)
        if (vigente) { setLote(actual); setRecientes(lista); setConfiguracion(config) }
      } catch (e) {
        if (vigente) setError(String(e))
      } finally {
        if (vigente) setCargando(false)
      }
    }
    void restaurar()
    return () => { vigente = false }
  }, [sesion])

  useEffect(() => {
    setIncorporaciones([])
    setRespuesta([])
    if (!loteId || estadoLote !== 'TERMINADO') return
    let vigente = true
    erp<Incorporacion[]>(ruta + '/' + loteId + '/incorporaciones', sesion)
      .then(filas => { if (vigente) setIncorporaciones(filas) })
      .catch(e => { if (vigente) setError(String(e)) })
    return () => { vigente = false }
  }, [loteId, estadoLote, sesion])

  const resumenEstados = proceso.datos?.avances.map(a => a.estado).join(',')
  useEffect(() => {
    if (!loteId || !baseProceso || resumenEstados === undefined) return
    let vigente = true
    erp<Incorporacion[]>(ruta + '/' + loteId + '/incorporaciones', sesion)
      .then(filas => { if (vigente) setIncorporaciones(filas) })
      .catch(() => { if (vigente) setError('No se pudieron actualizar las incorporaciones y las cuentas.') })
    return () => { vigente = false }
  }, [loteId, baseProceso, resumenEstados, sesion])

  async function cambiarConfiguracion() {
    if (!configuracion || ocupado) return
    const habilitado = !configuracion.habilitado
    if (!window.confirm(habilitado ? '¿Habilitar la incorporación excepcional 2026?' : '¿Deshabilitar nuevas incorporaciones 2026?')) return
    setOcupado(true)
    setError('')
    try {
      setConfiguracion(await erp<Configuracion>(ruta + '/configuracion-incorporacion', sesion, 'PUT', { habilitado }))
    } catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  async function incorporar(posicion?: number) {
    if (!loteId || !configuracion?.habilitado || ocupado) return
    const mensaje = posicion === undefined ? 'los diagnósticos elegibles del lote' : 'el PDF ' + posicion
    if (!window.confirm('¿Confirmas la incorporación histórica 2026 de ' + mensaje + '?')) return
    setOcupado(true)
    setError('')
    const base = ruta + '/' + loteId
    try {
      const url = posicion === undefined ? base + '/incorporar' : base + '/archivos/' + posicion + '/incorporar'
      setRespuesta(await erp<Incorporacion[]>(url, sesion, 'POST', posicion === undefined ? undefined : { aceptarTutor }))
      setIncorporaciones(await erp<Incorporacion[]>(base + '/incorporaciones', sesion))
      setAceptarTutor(false)
    } catch (e) {
      setError(String(e))
      const config = await erp<Configuracion>(ruta + '/configuracion-incorporacion', sesion).catch(() => undefined)
      if (config) setConfiguracion(config)
    } finally { setOcupado(false) }
  }

  async function actualizarCuentas() {
    if (!loteId || ocupado) return
    setOcupado(true)
    setError('')
    try { setIncorporaciones(await erp<Incorporacion[]>(ruta + '/' + loteId + '/incorporaciones', sesion)) }
    catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  useEffect(() => {
    if (!loteId || !procesando) return
    let vigente = true
    let reloj: ReturnType<typeof setTimeout>
    async function actualizar() {
      try {
        const actual = await erp<Lote>(ruta + '/' + loteId, sesion)
        if (!vigente) return
        setLote(actual)
        setError('')
        if (actual.estado === 'TERMINADO') {
          const historia = await erp<Resumen[]>(ruta, sesion)
          if (vigente) setRecientes(historia)
          return
        }
      } catch {
        if (vigente) setError('No se pudo actualizar el progreso. Se volverá a intentar.')
      }
      if (vigente) reloj = setTimeout(() => void actualizar(), 1600)
    }
    reloj = setTimeout(() => void actualizar(), 1000)
    return () => { vigente = false; clearTimeout(reloj) }
  }, [loteId, procesando, sesion])

  async function enviar(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    if (cargando || ocupado || procesando || !seleccionValida) return
    const opciones = opcionesLote(evento.currentTarget)
    setOcupado(true)
    setError('')
    setDetalle(undefined)
    let actual = recibiendo ? lote : undefined
    try {
      if (!actual) {
        actual = await erp<Lote>(ruta, sesion, 'POST', { cantidad: archivos.length, ...opciones })
        setLote(actual)
      }
      const porRecibir = actual.archivos.filter(a => a.estado === 'ESPERANDO')
      for (const [i, fila] of porRecibir.entries()) {
        setEnviando(fila.posicion)
        await subir(actual.id, fila.posicion, archivos[i])
        setLote(await erp<Lote>(ruta + '/' + actual.id, sesion))
      }
      setLote(await erp<Lote>(ruta + '/' + actual.id + '/diagnosticar', sesion, 'POST'))
      setRecientes(await erp<Resumen[]>(ruta, sesion))
    } catch (e) {
      setError(String(e))
      const recuperado = await (actual ? erp<Lote>(ruta + '/' + actual.id, sesion)
        : erp<Lote | undefined>(ruta + '/activo', sesion)).catch(() => undefined)
      if (recuperado) setLote(recuperado)
    } finally {
      setArchivos([])
      setSeleccion(valor => valor + 1)
      setEnviando(undefined)
      setOcupado(false)
    }
  }

  async function consultar(id: string) {
    if (!id || ocupado || procesando || recibiendo) return
    setOcupado(true)
    setError('')
    try { setLote(await erp<Lote>(ruta + '/' + id, sesion)); setDetalle(undefined) }
    catch (e) { setError(String(e)) }
    finally { setOcupado(false) }
  }

  const archivoActivo = lote?.archivos.find(a => a.posicion === detalle)
  const incorporados = new Map(incorporaciones.map(i => [i.posicion, i]))
  const revisiones = new Map(respuesta.filter(i => i.estado === 'REVISION').map(i => [i.posicion, i.motivo]))
  const puedeIncorporar = !automatizado && configuracion?.habilitado && estadoLote === 'TERMINADO'
  const avanceActivo = proceso.datos?.avances.find(a => a.posicion === detalle)
  return <section className="per-pagina" aria-label="Diagnóstico SIAGIE">
    <div className="erp-pagina-titulo"><div>
      <h2>Libretas SIAGIE</h2>
      <p>Carga libretas, revisa pendientes y consulta las versiones firmadas.</p>
    </div></div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {configuracion && <section className="per-panel" aria-labelledby="doc-config">
      <div className="per-panel-cabecera">
        <h3 id="doc-config">Incorporación excepcional 2026</h3>
        <span>{configuracion.habilitado ? 'Habilitada' : 'Deshabilitada'}</span>
      </div>
      <p className="per-texto">Registro histórico para el expediente documental. Las cuentas nuevas requieren activación segura.</p>
      {gestionaErp(sesion) && <div className="per-acciones">
        <button type="button" disabled={ocupado} onClick={() => void cambiarConfiguracion()}>
          {configuracion.habilitado ? 'Deshabilitar incorporación' : 'Habilitar incorporación'}
        </button>
      </div>}
    </section>}
    {cargando && <p className="per-texto" role="status">Consultando el lote activo…</p>}
    {!cargando && !procesando && <form className="per-panel" onSubmit={enviar}>
      <div className="per-panel-cabecera"><h3>{recibiendo ? 'Continuar recepción' : 'Cargar PDF'}</h3></div>
      {!recibiendo && <CamposCarga ocupado={ocupado} />}
      {requiereArchivos && <label className="per-campo">
        <span>{recibiendo ? 'Selecciona los archivos pendientes en el orden indicado' : 'Archivos PDF'}</span>
        <input key={seleccion} type="file" multiple accept=".pdf,application/pdf" disabled={ocupado}
          onChange={evento => {
            const lista = Array.from(evento.currentTarget.files ?? [])
            setError(lista.length > maximo ? 'Selecciona hasta 50 PDF.' : '')
            setArchivos(lista)
          }} />
      </label>}
      <p className="per-texto">{recibiendo && pendientes.length
        ? 'Posiciones pendientes: ' + pendientes.map(a => a.posicion).join(', ') + '.'
        : 'Hasta 50 archivos por lote y 10 MB por PDF.'}</p>
      {archivos.length > 0 && <p className="per-texto">{archivos.length} seleccionados</p>}
      <div className="per-acciones"><button className="boton-principal" disabled={ocupado || cargando || !seleccionValida}>
        {ocupado ? 'Enviando…' : recibiendo && !pendientes.length ? 'Iniciar procesamiento' : 'Cargar libretas'}
      </button></div>
    </form>}
    {!recibiendo && !procesando && recientes.length > 0 && <label className="per-campo">
      <span>Lotes recientes</span><select value={loteId ?? ''} disabled={ocupado} onChange={e => void consultar(e.target.value)}>
        <option value="">Seleccionar lote</option>
        {recientes.map(r => <option key={r.id} value={r.id}>
          {new Date(r.creadoEn).toLocaleString('es-PE', {timeZone:'America/Lima'})} · {r.cantidad} PDF · {etiqueta(r.estado)}
        </option>)}
      </select>
    </label>}
    {lote && <section className="per-panel" aria-labelledby="doc-lote">
      <div className="per-panel-cabecera"><h3 id="doc-lote">Progreso del lote</h3><span>{etiqueta(lote.estado)}</span></div>
      <p role="status">{lote.terminados} de {lote.cantidad} revisados</p>
      <progress aria-label="PDF revisados" value={lote.terminados} max={lote.cantidad} />
      {baseProceso && <ResumenProceso key={baseProceso} base={baseProceso} sesion={sesion}
        datos={proceso.datos} error={proceso.error} tutorias={tutorias.datos} errorTutorias={tutorias.error}
        modo={lote.modoPublicacion} recargar={proceso.recargar} />}
      <p className="per-texto">
        {['REVISION', 'DIAGNOSTICADO', 'DUPLICADO', 'ERROR'].map(estado =>
          lote.archivos.filter(a => a.estado === estado).length + ' · ' + etiqueta(estado)).join(' / ')}
      </p>
      {respuesta.length > 0 && <p role="status">
        {respuesta.filter(i => i.estado === 'INCORPORADO').length} incorporados · {revisiones.size} requieren revisión
      </p>}
      {incorporaciones.some(i => i.cuentaEstudiante === 'CONFIRMADA' || i.cuentaTutor === 'CONFIRMADA') &&
        <p className="per-texto">Identidad confirma el alta o la reutilización. Las cuentas nuevas quedan en resguardo hasta la activación segura.</p>}
      {(incorporaciones.length > 0 || (puedeIncorporar && lote.archivos.some(a => esCandidato(a) && !incorporados.has(a.posicion)))) &&
        <div className="per-acciones">
          {incorporaciones.length > 0 && <button type="button" disabled={ocupado} onClick={() => void actualizarCuentas()}>
            Actualizar estado de cuentas
          </button>}
          {puedeIncorporar && lote.archivos.some(a => esCandidato(a) && !incorporados.has(a.posicion)) &&
            <button type="button" className="boton-principal" disabled={ocupado} onClick={() => void incorporar()}>
              Confirmar incorporación del lote
            </button>}
        </div>}
      {lote.archivos.map(a => {
        const incorporacion = incorporados.get(a.posicion)
        const avance = proceso.datos?.avances.find(item => item.posicion === a.posicion)
        return <div className="per-fila" key={a.posicion}>
          <div>
            <strong>PDF {a.posicion}</strong>
            <small>{a.posicion === enviando ? 'Cargando' : (incorporacion ? 'Diagnóstico original · ' : '') + etiqueta(a.estado)}</small>
            {avance && <small><strong>{estadoLibreta(avance.estado)}</strong>{avance.motivo && ' · ' + avance.motivo}</small>}
            {revisiones.get(a.posicion) && <small>{revisiones.get(a.posicion)}</small>}
            {incorporacion && <>
              <EstadoIncorporacion />
              {incorporacion.cuentaEstudiante && <small>
                Cuenta de estudiante · {estadoCuenta[incorporacion.cuentaEstudiante]}
              </small>}
              {incorporacion.cuentaTutor && <small>
                Cuenta de tutor · {estadoCuenta[incorporacion.cuentaTutor]}
              </small>}
            </>}
          </div>
          {a.diagnostico && <button type="button" aria-pressed={detalle === a.posicion}
            onClick={() => { setDetalle(a.posicion); setAceptarTutor(false) }}>Ver diagnóstico del PDF {a.posicion}</button>}
        </div>
      })}
    </section>}
    {archivoActivo && <Detalle archivo={archivoActivo} incorporacion={incorporados.get(archivoActivo.posicion)} />}
    {baseProceso && avanceActivo && archivoActivo &&
      <DetalleProceso key={baseProceso + '/' + avanceActivo.posicion} base={baseProceso} avance={avanceActivo}
        sesion={sesion} recargar={proceso.recargar}
        tutoriaEnResumen={tutorias.datos.some(t => t.posiciones.includes(avanceActivo.posicion))}
        zonaTutor={archivoActivo.diagnostico?.pdf?.tutor[0]}
        zonaDireccion={archivoActivo.diagnostico?.pdf?.direccion[0]} />}
    {puedeIncorporar && archivoActivo && esCandidato(archivoActivo) && !incorporados.has(archivoActivo.posicion) &&
      <section className="per-panel" aria-label={'Incorporación del PDF ' + archivoActivo.posicion}>
        {archivoActivo.diagnostico?.pdf?.datos.tutor && <label>
          <input type="checkbox" checked={aceptarTutor} disabled={ocupado}
            onChange={evento => setAceptarTutor(evento.currentTarget.checked)} />
          Verifiqué el tutor de igual nombre y autorizo reutilizar su ficha si existe una sola coincidencia.
        </label>}
        <div className="per-acciones">
          <button type="button" className="boton-principal" disabled={ocupado}
            onClick={() => void incorporar(archivoActivo.posicion)}>Confirmar incorporación del PDF {archivoActivo.posicion}</button>
        </div>
      </section>}
  </section>
}

export function DocumentosModulo({ sesion }: { sesion: Sesion }) {
  const [vista, setVista] = useState<'libretas' | 'firmas' | 'certificados' | 'trabajo'>('libretas')
  return <div className="per-pagina">
    <nav className="doc-navegacion" aria-label="Documentos">
      <button type="button" aria-pressed={vista === 'libretas'} onClick={() => setVista('libretas')}>Libretas SIAGIE</button>
      <button type="button" aria-pressed={vista === 'firmas'} onClick={() => setVista('firmas')}>Firmas y sellos</button>
      <button type="button" aria-pressed={vista === 'certificados'} onClick={() => setVista('certificados')}>Certificados de talleres</button>
      <button type="button" aria-pressed={vista === 'trabajo'} onClick={() => setVista('trabajo')}>Certificados de trabajo</button>
    </nav>
    {vista === 'libretas' && <LibretasSiagie sesion={sesion} />}
    {vista === 'firmas' && <FirmasDocumentales sesion={sesion} />}
    {vista === 'certificados' && <CertificadosTalleres sesion={sesion} />}
    {vista === 'trabajo' && <CertificadosTrabajo sesion={sesion} />}
  </div>
}

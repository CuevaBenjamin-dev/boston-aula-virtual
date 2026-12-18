import { Fragment, useEffect, useRef, useState, type FormEvent } from 'react'
import { erp, tokenCsrf } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'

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
type Lote = Omit<Resumen, 'creadoEn'> & { terminados: number; archivos: Archivo[] }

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

function Detalle({ archivo }: { archivo: Archivo }) {
  const titulo = useRef<HTMLHeadingElement>(null)
  useEffect(() => { titulo.current?.focus() }, [archivo.posicion])
  const diagnostico = archivo.diagnostico
  if (!diagnostico) return null
  const pdf = diagnostico.pdf
  return <section className="per-panel" aria-labelledby="doc-detalle">
    <div className="per-panel-cabecera"><h3 id="doc-detalle" ref={titulo} tabIndex={-1}>Diagnóstico del PDF {archivo.posicion}</h3></div>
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
        <h4>Conciliación</h4>
        <dl className="per-datos">{conciliaciones.map(([clave, nombre]) =>
          <Fragment key={clave}><dt>{nombre}</dt><dd>{etiqueta(diagnostico.conciliacion?.[clave]?.estado ?? 'DATOS_INSUFICIENTES')}</dd></Fragment>)}</dl>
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

export function DocumentosModulo({ sesion }: { sesion: Sesion }) {
  const [lote, setLote] = useState<Lote>()
  const [recientes, setRecientes] = useState<Resumen[]>([])
  const [archivos, setArchivos] = useState<File[]>([])
  const [seleccion, setSeleccion] = useState(0)
  const [detalle, setDetalle] = useState<number>()
  const [enviando, setEnviando] = useState<number>()
  const [ocupado, setOcupado] = useState(false)
  const [cargando, setCargando] = useState(true)
  const [error, setError] = useState('')
  const pendientes = lote?.archivos.filter(a => a.estado === 'ESPERANDO') ?? []
  const loteId = lote?.id
  const estadoLote = lote?.estado
  const recibiendo = estadoLote === 'RECIBIENDO'
  const procesando = estadoLote === 'PROCESANDO'
  const requiereArchivos = !recibiendo || pendientes.length > 0
  const seleccionValida = recibiendo ? archivos.length === pendientes.length : archivos.length > 0 && archivos.length <= maximo

  useEffect(() => {
    let vigente = true
    async function restaurar() {
      try {
        const [activo, lista] = await Promise.all([
          erp<Lote | undefined>(ruta + '/activo', sesion),
          erp<Resumen[]>(ruta, sesion),
        ])
        const id = lista[0]?.id
        const actual = activo ?? (id ? await erp<Lote>(ruta + '/' + id, sesion) : undefined)
        if (vigente) { setLote(actual); setRecientes(lista) }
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
    setOcupado(true)
    setError('')
    setDetalle(undefined)
    let actual = recibiendo ? lote : undefined
    try {
      if (!actual) {
        actual = await erp<Lote>(ruta, sesion, 'POST', { cantidad: archivos.length })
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
  return <section className="per-pagina" aria-label="Diagnóstico SIAGIE">
    <div className="erp-pagina-titulo"><div>
      <h2>Diagnóstico SIAGIE</h2>
      <p>Carga libretas y revisa la identificación, las coincidencias y las zonas de firma.</p>
    </div></div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {cargando && <p className="per-texto" role="status">Consultando el lote activo…</p>}
    {!cargando && !procesando && <form className="per-panel" onSubmit={enviar}>
      <div className="per-panel-cabecera"><h3>{recibiendo ? 'Continuar recepción' : 'Cargar PDF'}</h3></div>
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
        {ocupado ? 'Enviando…' : recibiendo && !pendientes.length ? 'Iniciar diagnóstico' : 'Cargar y diagnosticar'}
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
      <p className="per-texto">
        {['REVISION', 'DIAGNOSTICADO', 'DUPLICADO', 'ERROR'].map(estado =>
          lote.archivos.filter(a => a.estado === estado).length + ' · ' + etiqueta(estado)).join(' / ')}
      </p>
      {lote.archivos.map(a => <div className="per-fila" key={a.posicion}>
        <div><strong>PDF {a.posicion}</strong><small>{a.posicion === enviando ? 'Cargando' : etiqueta(a.estado)}</small></div>
        {a.diagnostico && <button type="button" aria-pressed={detalle === a.posicion}
          onClick={() => setDetalle(a.posicion)}>Ver diagnóstico del PDF {a.posicion}</button>}
      </div>)}
    </section>}
    {archivoActivo && <Detalle archivo={archivoActivo} />}
  </section>
}

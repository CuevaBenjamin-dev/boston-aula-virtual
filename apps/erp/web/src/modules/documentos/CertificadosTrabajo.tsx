import { useEffect, useState, type FormEvent } from 'react'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { CredencialTemporal, type Credencial } from '../../shared/ui/CredencialTemporal'
import { IconoInstitucional } from '../../shared/ui/IconoInstitucional'

type Fila = { id: string; nombres: string; apellidos: string; dni: string; cargo: string;
  emision: string; firmante: string; publicadoEn: string | null }
type Acceso = { estado: string; usuario: string | null; claveTemporal: string | null }
type Emision = { certificado: Fila; acceso: Acceso }
type Identidad = { personaId: string; nombres: string; apellidos: string }
type ConsultaDni =
  | { estado: 'existente'; identidad: Identidad }
  | { estado: 'nuevo' }
  | { estado: 'error' | 'conflicto'; mensaje: string }
const ruta = '/documentos/certificados-trabajo'
const firmas: Record<string,string> = { YAELI: 'Yaelí Capellán Rodríguez', ELIAS: 'Elías Capellán Rodríguez' }
const filtros = { anio: '', dni: '', nombres: '', apellidos: '', firmante: '' }
const datos = { nombres: '', apellidos: '', dni: '', genero: '', cargo: '', inicio: '', fin: '',
  emision: '', firmante: '', tieneCuenta: '' }

export function CertificadosTrabajo({ sesion }: { sesion: Sesion }) {
  const [formulario, setFormulario] = useState(datos)
  const [busqueda, setBusqueda] = useState(filtros)
  const [cargos, setCargos] = useState<string[]>([])
  const [filas, setFilas] = useState<Fila[]>([])
  const [pagina, setPagina] = useState(0)
  const [recarga, setRecarga] = useState(0)
  const [cargando, setCargando] = useState(true)
  const [ocupado, setOcupado] = useState(false)
  const [idEmision, setIdEmision] = useState(() => crypto.randomUUID())
  const [confirmar, setConfirmar] = useState<Fila | null>(null)
  const [respuestaDni, setRespuestaDni] = useState<{ dni: string; consulta: ConsultaDni } | null>(null)
  const [descarte, setDescarte] = useState<Fila | null>(null)
  const [textoDescarte, setTextoDescarte] = useState('')
  const [credencial, setCredencial] = useState<Credencial | null>(null)
  const [reintento, setReintento] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [errorConsulta, setErrorConsulta] = useState('')
  const [aviso, setAviso] = useState('')

  useEffect(() => {
    void erp<string[]>(ruta + '/cargos', sesion).then(setCargos).catch(e => setError(e.message))
  }, [sesion])
  useEffect(() => {
    let vigente = true
    const parametros = new URLSearchParams({ pagina: String(pagina) })
    for (const [clave, valor] of Object.entries(busqueda)) if (valor.trim()) parametros.set(clave, valor.trim())
    const espera = window.setTimeout(() => {
      setCargando(true); setErrorConsulta('')
      void erp<Fila[]>(ruta + '?' + parametros, sesion)
        .then(resultado => { if (vigente) setFilas(resultado) })
        .catch(e => { if (vigente) { setErrorConsulta(e.message); setFilas([]) } })
        .finally(() => { if (vigente) setCargando(false) })
    }, 180)
    return () => { vigente = false; window.clearTimeout(espera) }
  }, [sesion, busqueda, pagina, recarga])

  const dni = formulario.dni
  const consulta = respuestaDni?.dni === dni ? respuestaDni.consulta : null
  const dniCompleto = /^[0-9]{8}$/.test(dni)
  const manual = consulta?.estado === 'nuevo'
  const identidad = consulta?.estado === 'existente' ? consulta.identidad : null
  const puedeEmitir = dniCompleto && (manual || identidad !== null)

  useEffect(() => {
    if (!/^[0-9]{8}$/.test(dni)) return
    const abortar = new AbortController()
    function recibir(consulta: ConsultaDni) {
      if (!abortar.signal.aborted) setRespuestaDni({ dni, consulta })
    }
    async function consultar() {
      try {
        const respuesta = await fetch('/api/erp/v1' + ruta + '/identidad?' + new URLSearchParams({ dni }),
          { signal: abortar.signal, cache: 'no-store' })
        if (respuesta.status === 409) {
          const detalle = await respuesta.json()
          recibir({ estado: 'conflicto', mensaje: detalle.mensaje })
          return
        }
        if (!respuesta.ok) throw new Error('Consulta no disponible')
        const ficha: Identidad | { personaId: null } = await respuesta.json()
        recibir(ficha.personaId === null ? { estado: 'nuevo' } : { estado: 'existente', identidad: ficha })
      } catch {
        recibir({
          estado: 'error', mensaje: 'No se pudo consultar el DNI. Vuelve a ingresarlo para reintentar.',
        })
      }
    }
    void consultar()
    return () => abortar.abort()
  }, [dni])

  function accesoResultado(acceso: Acceso, id: string) {
    if (acceso.estado === 'CREADA' && acceso.usuario && acceso.claveTemporal) {
      setCredencial({ usuario: acceso.usuario, claveTemporal: acceso.claveTemporal })
      setAviso('Certificado emitido y cuenta docente habilitada.')
    } else if (acceso.estado === 'REUTILIZADA') {
      setAviso('Certificado emitido y cuenta docente vinculada.')
    } else if (acceso.estado === 'SIN_CUENTA') {
      setAviso('Certificado emitido. Identidad no encuentra una cuenta para esta persona.')
    } else if (acceso.estado === 'PENDIENTE') {
      setAviso('Certificado emitido. La comprobación de la cuenta está pendiente.')
      setReintento(id)
    } else {
      setAviso('Certificado emitido. La cuenta tiene un conflicto que debe revisarse en Identidad.')
    }
  }

  async function emitir() {
    if (!puedeEmitir || ocupado) return
    setOcupado(true); setError(''); setAviso(''); setCredencial(null); setReintento(null)
    try {
      const resultado = await erp<Emision>(ruta, sesion, 'POST', {
        ...formulario, id: idEmision, tieneCuenta: formulario.tieneCuenta === 'si',
        personaId: identidad?.personaId,
        nombres: identidad?.nombres ?? formulario.nombres,
        apellidos: identidad?.apellidos ?? formulario.apellidos,
      })
      accesoResultado(resultado.acceso, resultado.certificado.id)
      setRespuestaDni(null)
      setIdEmision(crypto.randomUUID())
      setFormulario(datos); setPagina(0); setRecarga(n => n+1)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'No se pudo emitir el certificado.')
    } finally { setOcupado(false) }
  }

  async function reintentarCuenta(id: string) {
    setOcupado(true); setError(''); setReintento(null)
    try { accesoResultado(await erp<Acceso>(ruta + '/' + id + '/cuenta', sesion, 'POST'), id) }
    catch (e) { setReintento(id); setError(e instanceof Error ? e.message : 'Cuenta pendiente.') }
    finally { setOcupado(false) }
  }

  async function publicar(fila: Fila) {
    setOcupado(true); setError(''); setAviso('')
    try {
      const actualizada = await erp<Fila>(ruta + '/' + fila.id + '/publicar', sesion, 'POST')
      setFilas(actual => actual.map(item => item.id === fila.id ? actualizada : item))
      setAviso('Certificado publicado para el docente.')
      setConfirmar(null)
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo publicar el certificado.') }
    finally { setOcupado(false) }
  }

  async function descartar(fila: Fila) {
    setOcupado(true); setError(''); setAviso(''); setCredencial(null)
    try {
      await erp<void>(ruta + '/' + fila.id + '/descartar', sesion, 'POST', { confirmacion: textoDescarte })
      setDescarte(null)
      if (reintento === fila.id) setReintento(null)
      setRecarga(n => n+1)
      setAviso('Certificado descartado y conservado en el archivo privado.')
    } catch (e) { setError(e instanceof Error ? e.message : 'No se pudo descartar el certificado.') }
    finally { setOcupado(false) }
  }

  const campo = (clave: keyof typeof datos, valor: string) => {
    if (clave === 'dni') {
      const actualizado = valor.replace(/[^0-9]/g, '').slice(0, 8)
      if (actualizado === dni) return
      setRespuestaDni(null)
      setError('')
      setIdEmision(crypto.randomUUID())
      setFormulario(actual => ({ ...actual, dni: actualizado, nombres: '', apellidos: '' }))
      return
    }
    setFormulario(actual => ({ ...actual, [clave]: valor }))
  }
  return <>
    <div className="erp-pagina-titulo"><h2>Certificados de trabajo</h2></div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {aviso && <p className="per-aviso" role="status">{aviso}</p>}
    {credencial && <CredencialTemporal datos={credencial} cerrar={() => setCredencial(null)} cambioObligatorio={false} copiar />}
    {reintento && <button type="button" className="per-secundario" disabled={ocupado}
      onClick={() => void reintentarCuenta(reintento)}>Reintentar comprobación de cuenta</button>}
    <section className="per-panel">
      <div className="per-panel-cabecera"><h3>Emitir certificado</h3></div>
      <form onSubmit={(evento: FormEvent<HTMLFormElement>) => { evento.preventDefault(); void emitir() }}>
        <fieldset className="trabajo-campos" disabled={ocupado}>
          <legend className="sr-only">Datos de emisión</legend>
          <label className="per-campo">DNI<input value={dni} required maxLength={8} pattern="[0-9]{8}" inputMode="numeric"
            aria-describedby={dniCompleto ? 'trabajo-estado-dni' : undefined} onChange={e => campo('dni',e.target.value)} /></label>
          {([['nombres','Nombres'],['apellidos','Apellidos']] as const).map(([id, etiqueta]) =>
            <label className="per-campo" key={id}>{etiqueta}<input required={manual} readOnly={!manual}
              value={identidad?.[id] ?? formulario[id]} maxLength={200} onChange={e => campo(id,e.target.value)} /></label>)}
          <label className="per-campo">Género<select required value={formulario.genero} onChange={e => campo('genero',e.target.value)}>
            <option value="">Seleccionar</option><option value="MASCULINO">Masculino</option><option value="FEMENINO">Femenino</option>
          </select></label>
          <label className="per-campo">Cargo<select required value={formulario.cargo} onChange={e => campo('cargo',e.target.value)}>
            <option value="">Seleccionar</option>{cargos.map(cargo => <option key={cargo}>{cargo}</option>)}
          </select></label>
          {([['inicio','Inicio laboral','month'],['fin','Fin laboral','month'],['emision','Fecha de emisión','date']] as const)
            .map(([id, etiqueta, tipo]) => <label className="per-campo" key={id}>{etiqueta}
              <input required type={tipo} value={formulario[id]} onChange={e => campo(id,e.target.value)} />
            </label>)}
          <label className="per-campo">Firmante<select required value={formulario.firmante} onChange={e => campo('firmante',e.target.value)}>
            <option value="">Seleccionar</option>{Object.entries(firmas).map(([id,nombre]) => <option key={id} value={id}>{nombre}</option>)}
          </select></label>
          <label className="per-campo">¿Tiene cuenta en el Aula Virtual?<select required value={formulario.tieneCuenta}
            onChange={e => campo('tieneCuenta',e.target.value)}><option value="">Seleccionar</option>
            <option value="si">Sí</option><option value="no">No</option>
          </select></label>
        </fieldset>
        {dniCompleto && <p id="trabajo-estado-dni" role={consulta?.estado === 'error' || consulta?.estado === 'conflicto' ? 'alert' : 'status'}>
          {consulta === null ? 'Consultando DNI…' : manual ? 'DNI sin ficha. Ingresa los nombres y apellidos.'
            : consulta.estado === 'existente' ? 'Ficha encontrada en Personas.' : 'mensaje' in consulta ? consulta.mensaje : ''}
        </p>}
        <button className="boton-principal" type="submit" disabled={ocupado || !puedeEmitir}>{ocupado ? 'Procesando…' : 'Emitir certificado'}</button>
      </form>
    </section>
    <section className="per-panel">
      <div className="per-panel-cabecera"><h3>Certificados emitidos</h3></div>
      <fieldset className="trabajo-campos" aria-label="Filtros de certificados emitidos">
        {([['anio','Año de emisión'],['dni','DNI'],['nombres','Nombres'],['apellidos','Apellidos']] as const).map(([id,etiqueta]) =>
          <label className="per-campo" key={id}>{etiqueta}<input value={busqueda[id]} inputMode={id === 'anio' || id === 'dni' ? 'numeric' : undefined}
            maxLength={id === 'anio' ? 4 : id === 'dni' ? 8 : 200} onChange={e => {
              setBusqueda(actual => ({ ...actual, [id]: e.target.value })); setPagina(0)
            }} /></label>)}
        <label className="per-campo">Firmante<select value={busqueda.firmante} onChange={e => {
          setBusqueda(actual => ({ ...actual, firmante: e.target.value })); setPagina(0)
        }}><option value="">Todos</option>{Object.entries(firmas).map(([id,nombre]) => <option key={id} value={id}>{nombre}</option>)}
        </select></label>
      </fieldset>
      {errorConsulta && <p role="alert">{errorConsulta}</p>}
      {cargando && <p role="status">Consultando certificados…</p>}
      {!cargando && !filas.length && !errorConsulta && <p>No hay certificados para estos filtros.</p>}
      {filas.length > 0 && <table className="trabajo-tabla">
        <thead><tr><th scope="col">Docente</th><th scope="col">DNI</th><th scope="col">Emisión</th>
          <th scope="col">Firmante</th><th scope="col">Estado</th><th scope="col">Acciones</th></tr></thead>
        <tbody>{filas.slice(0,15).map(fila => {
          const enlace = '/api/erp/v1' + ruta + '/' + fila.id + '/pdf'
          return <tr key={fila.id}><td><strong>{fila.nombres} {fila.apellidos}</strong></td><td>{fila.dni}</td>
            <td>{fila.emision}</td><td>{firmas[fila.firmante]}</td><td>{fila.publicadoEn ? 'Publicado' : 'Emitido'}</td>
            <td><div className="cert-acciones cert-acciones-consulta">
              <a href={enlace} target="_blank" rel="noopener noreferrer">Ver</a>
              <a href={enlace + '?descargar=true'} download>Descargar</a>
              {!fila.publicadoEn && <>
                <button type="button" className="cert-accion-publicar" disabled={ocupado || !!descarte}
                  onClick={() => setConfirmar(fila)}><IconoInstitucional nombre="documentos" />Publicar</button>
                <button type="button" className="per-peligro" disabled={ocupado || !!confirmar}
                  onClick={() => { setDescarte(fila); setTextoDescarte('') }}>Descartar</button>
              </>}
            </div></td>
          </tr>
        })}</tbody>
      </table>}
      {(pagina > 0 || filas.length > 15) && <div className="per-paginacion">
        <button type="button" disabled={pagina === 0} onClick={() => setPagina(n => n-1)}>Anterior</button>
        <span>Página {pagina+1}</span>
        <button type="button" disabled={filas.length <= 15} onClick={() => setPagina(n => n+1)}>Siguiente</button>
      </div>}
    </section>
    {confirmar && <section className="per-panel" role="group" aria-label="Confirmar publicación">
      <p>¿Publicar el certificado para {confirmar.nombres} {confirmar.apellidos} en Mis documentos?</p>
      <button type="button" className="boton-principal" disabled={ocupado} onClick={() => void publicar(confirmar)}>Confirmar publicación</button>
      <button type="button" className="per-secundario" disabled={ocupado} onClick={() => setConfirmar(null)}>Cancelar</button>
    </section>}
    {descarte && <section className="per-panel" role="group" aria-label="Confirmar descarte">
      <p>El certificado sin publicar de {descarte.nombres} {descarte.apellidos} se conservará en el archivo privado.</p>
      <label className="per-campo">Escribe DESCARTAR para confirmar<input value={textoDescarte}
        onChange={e => setTextoDescarte(e.target.value)} autoComplete="off" /></label>
      <button type="button" className="per-peligro" disabled={ocupado || textoDescarte !== 'DESCARTAR'}
        onClick={() => void descartar(descarte)}>Descartar certificado</button>
      <button type="button" className="per-secundario" disabled={ocupado} onClick={() => setDescarte(null)}>Cancelar</button>
    </section>}
  </>
}

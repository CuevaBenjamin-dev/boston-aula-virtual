import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router-dom'
import { erp, tokenCsrf } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { CredencialTemporal, type Credencial } from '../../shared/ui/CredencialTemporal'
import { IconoInstitucional } from '../../shared/ui/IconoInstitucional'

type Fila = { id: string; nombres: string; apellidos: string; dni: string; cargo: string;
  emision: string; firmante: string; publicadoEn: string | null }
type Acceso = { estado: string; usuario: string | null; claveTemporal: string | null }
type Emision = { certificado: Fila; acceso: Acceso }
type Candidata = { id: string; nombres: string; apellidos: string; documento: string; motivo: string; confirmable: boolean }
type Revision = { mensaje: string; candidatas: Candidata[] }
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
  const [revision, setRevision] = useState<Revision | null>(null)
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

  async function emitir(candidata?: Candidata) {
    setOcupado(true); setError(''); setAviso(''); setCredencial(null); setReintento(null)
    try {
      const respuesta = await fetch('/api/erp/v1' + ruta, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': tokenCsrf() },
        body: JSON.stringify({ ...formulario, id: idEmision, tieneCuenta: formulario.tieneCuenta === 'si',
          confirmacion: candidata && { id: candidata.id, nombres: candidata.nombres, apellidos: candidata.apellidos },
        }),
      })
      if (!respuesta.ok) {
        const detalle = await respuesta.json().catch(() => null) as Partial<Revision> | null
        if (respuesta.status === 409 && detalle?.candidatas?.length) {
          setRevision({ mensaje: detalle.mensaje ?? 'Revisa la identidad de la persona.', candidatas: detalle.candidatas })
          return
        }
        setRevision(null)
        throw new Error(detalle?.mensaje ?? `No se pudo emitir el certificado (${respuesta.status}).`)
      }
      const resultado: Emision = await respuesta.json()
      accesoResultado(resultado.acceso, resultado.certificado.id)
      setRevision(null)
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
    setRevision(null)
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
          {([['nombres','Nombres'],['apellidos','Apellidos'],['dni','DNI']] as const).map(([id, etiqueta]) =>
            <label className="per-campo" key={id}>{etiqueta}<input required value={formulario[id]}
              maxLength={id === 'dni' ? 8 : 200} pattern={id === 'dni' ? '[0-9]{8}' : undefined}
              inputMode={id === 'dni' ? 'numeric' : undefined} onChange={e => campo(id,e.target.value)} /></label>)}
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
        <button className="boton-principal" type="submit" disabled={ocupado || !!revision}>{ocupado ? 'Procesando…' : 'Emitir certificado'}</button>
      </form>
      {revision && <div className="per-aviso" role="group" aria-label="Revisión de identidad">
        <p>{revision.mensaje}</p>
        {revision.candidatas.map(candidata => <div className="per-fila" key={candidata.id}>
          <div><strong>{candidata.nombres} {candidata.apellidos}</strong>
            <small>{[candidata.documento, candidata.motivo].filter(Boolean).join(' · ')}</small></div>
          <div className="cert-acciones">
            <Link to={'/personas/' + candidata.id}>Revisar en Personas</Link>
            {candidata.confirmable && <button type="button" className="boton-principal" disabled={ocupado}
              onClick={() => void emitir(candidata)}>Confirmar identidad y emitir</button>}
          </div>
        </div>)}
        <button type="button" className="per-secundario" disabled={ocupado} onClick={() => setRevision(null)}>Cancelar revisión</button>
      </div>}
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

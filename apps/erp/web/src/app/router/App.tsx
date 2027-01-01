import { useCallback, useEffect, useState } from 'react'
import { BrowserRouter, Link, Navigate, Route, Routes, useOutletContext } from 'react-router-dom'
import { ErpLayout, type ContextoErp } from '../layouts/ErpLayout'
import { puedeGestionarSolicitudes, rutaSolicitudesAcceso, textoEsperaSuperada } from '../solicitudesAcceso'
import { AdministracionCuentas } from './AdministracionCuentas'
import { RolesPermisos } from './RolesPermisos'
import { SolicitudesAcceso } from './SolicitudesAcceso'
import { consultarSesion, cerrarSesion, permiteModulo, type Sesion } from '../../shared/api/sesion'
import { modulos } from '../../shared/lib/modulos'
import { EstadoPendiente } from '../../shared/ui/EstadoPendiente'
import { PersonasModulo } from '../../modules/personas/PersonasModulo'
import { OfertaModulo } from '../../modules/oferta/OfertaModulo'
import { MatriculasModulo } from '../../modules/matriculas/MatriculasModulo'
import { AsignacionesModulo } from '../../modules/asignaciones/AsignacionesModulo'
import { AsistenciaModulo } from '../../modules/asistencia/AsistenciaModulo'
import { DocumentosModulo } from '../../modules/documentos/DocumentosModulo'
import { erp } from '../../shared/api/erp'

type Resumen = { anio: number | null; personas: number; borradores: number; vigentes: number;
  retiradas: number; finalizadas: number; secciones: number; docentesActivos: number; integracionesPendientes: number }

function Inicio({ sesion }: { sesion: Sesion }) {
  const { solicitudesAcceso, errorSolicitudesAcceso } = useOutletContext<ContextoErp>()
  const [resumen, setResumen] = useState<Resumen | null>(null)
  const [error, setError] = useState('')
  useEffect(() => { void erp<Resumen>('/resumen', sesion).then(setResumen).catch(e => setError(String(e))) }, [sesion])
  return <div className="pagina">
    <div className="erp-pagina-titulo"><div><p className="etiqueta">BOSTON BILINGUAL SCHOOL</p>
      <p>{resumen?.anio ? `Último año configurado: ${resumen.anio}` : 'Crea un año escolar en Oferta académica para comenzar.'}</p></div></div>
    {error && <p className="per-aviso" role="alert">{error}</p>}
    {!resumen && !error && <p role="status">Cargando cifras del ERP…</p>}
    {resumen && <div className="erp-indicadores" aria-label="Cifras persistidas">
      {([['Personas',resumen.personas],['Matrículas vigentes',resumen.vigentes],['Borradores',resumen.borradores],
        ['Retiradas',resumen.retiradas],['Finalizadas',resumen.finalizadas],['Secciones',resumen.secciones],
        ['Docentes activos',resumen.docentesActivos],['Integraciones pendientes',resumen.integracionesPendientes]] as const)
        .map(([etiqueta,cifra])=><div className="erp-indicador" key={etiqueta}><span>{etiqueta}</span><strong>{cifra}</strong></div>)}</div>}
    <div className="cuadricula" aria-label="Módulos disponibles">
      {modulos.filter(modulo => permiteModulo(sesion, modulo.ruta)).map((modulo, indice) => <Link className="tarjeta-modulo" key={modulo.ruta}
        to={'/' + modulo.ruta}>
        <span className="numero">0{indice + 1} / MÓDULO</span>
        <strong>{modulo.nombre}</strong>
        <span>{modulo.resumen}</span>
        <small>{['personas','oferta','matriculas','asignaciones','asistencia','documentos'].includes(modulo.ruta) ? 'ABRIR MÓDULO' : 'EN DESARROLLO'} <span aria-hidden="true">→</span></small>
      </Link>)}
      {puedeGestionarSolicitudes(sesion) && <Link className="tarjeta-modulo" to={rutaSolicitudesAcceso}>
        <strong>Solicitudes de acceso</strong>
        <span className="per-texto">{solicitudesAcceso
          ? (solicitudesAcceso.total === 1 ? '1 solicitud pendiente' : `${solicitudesAcceso.total} solicitudes pendientes`)
          : errorSolicitudesAcceso ? 'Conteo no disponible' : 'Consultando pendientes…'}</span>
        {!!solicitudesAcceso?.vencidas && <p className="per-texto erp-solicitudes-aviso">{textoEsperaSuperada(solicitudesAcceso.vencidas)}</p>}
        {errorSolicitudesAcceso && solicitudesAcceso && <p className="per-texto">Último conteo disponible</p>}
        <small>ABRIR BANDEJA <span aria-hidden="true">→</span></small>
      </Link>}
    </div>
  </div>
}

export default function App() {
  const [sesion, setSesion] = useState<Sesion | null>(null)
  const [error, setError] = useState('')
  const actualizarSesion = useCallback(() => {
    void consultarSesion().then(nueva => {
      setSesion(actual => actual && actual.autenticado === nueva.autenticado && actual.usuario === nueva.usuario
        && actual.rol === nueva.rol && JSON.stringify(actual.modulos) === JSON.stringify(nueva.modulos) ? actual : nueva)
      setError('')
    }).catch(e => setError(String(e)))
  }, [])
  useEffect(() => {
    actualizarSesion()
    const refrescar = () => { if (!document.hidden) actualizarSesion() }
    const intervalo = window.setInterval(refrescar, 5000)
    window.addEventListener('focus', refrescar)
    return () => { window.clearInterval(intervalo); window.removeEventListener('focus', refrescar) }
  }, [actualizarSesion])
  if (error) return <div className="acceso" role="alert"><div className="acceso-caja">
    <p className="etiqueta">ERP INSTITUCIONAL</p><h1>No se pudo abrir el ERP</h1>
    <p>{error}</p><button type="button" onClick={() => location.reload()}>Reintentar</button>
  </div></div>
  if (!sesion) return <div className="acceso"><p>Cargando Boston ERP…</p></div>
  const admin = sesion.rol === 'ADMINISTRADOR'
  if (!sesion.autenticado && !admin) return <div className="acceso"><div className="acceso-caja">
    <div className="bbs" aria-hidden="true"><b>B</b><b>B</b><b>S</b></div>
    <p className="etiqueta">BOSTON BILINGUAL SCHOOL</p>
    <h1>ERP institucional<span className="punto">.</span></h1>
    <p>{sesion.rol ? 'Esta cuenta no tiene acceso al ERP.' : 'Ingresa con tu cuenta institucional.'}</p>
    {sesion.rol ? <button type="button" onClick={() => cerrarSesion(sesion.csrf)}>Salir de esta cuenta</button>
      : <a className="boton-principal" href="/oauth2/authorization/boston-erp">Iniciar sesión</a>}
  </div></div>
  const permitidos = modulos.filter(modulo => permiteModulo(sesion, modulo.ruta))
  const inicio = permiteModulo(sesion, 'inicio')
  const destino = admin ? '/administracion/cuentas' : permitidos[0] ? '/' + permitidos[0].ruta
    : puedeGestionarSolicitudes(sesion) ? rutaSolicitudesAcceso : '/sin-acceso'
  return <BrowserRouter><Routes>
    <Route element={<ErpLayout sesion={sesion} />}>
      <Route index element={inicio ? <Inicio sesion={sesion} /> : <Navigate to={destino} replace />} />
      {admin && <Route path="/administracion/cuentas" element={<AdministracionCuentas sesion={sesion} />} />}
      {admin && <Route path="/administracion/roles" element={<RolesPermisos sesion={sesion} alGuardar={actualizarSesion} />} />}
      {permiteModulo(sesion, 'personas') && <Route path="personas/*" element={<PersonasModulo sesion={sesion} />} />}
      {permiteModulo(sesion, 'oferta') && <Route path="oferta/*" element={<OfertaModulo sesion={sesion} />} />}
      {permiteModulo(sesion, 'matriculas') && <Route path="matriculas/*" element={<MatriculasModulo sesion={sesion} />} />}
      {permiteModulo(sesion, 'asignaciones') && <Route path="asignaciones/*" element={<AsignacionesModulo sesion={sesion} />} />}
      {permiteModulo(sesion, 'asistencia') && <Route path="asistencia/*" element={<AsistenciaModulo sesion={sesion} />} />}
      {permiteModulo(sesion, 'documentos') && <Route path="documentos" element={<DocumentosModulo sesion={sesion} />} />}
      {puedeGestionarSolicitudes(sesion) && <Route path={rutaSolicitudesAcceso} element={<SolicitudesAcceso sesion={sesion} />} />}
      {permitidos.filter(modulo => modulo.ruta === 'atencion').map(modulo => <Route key={modulo.ruta} path={modulo.ruta}
        element={<EstadoPendiente modulo={modulo} />} />)}
      <Route path="/sin-acceso" element={<p className="pagina" role="status">Tu rol no tiene módulos habilitados.</p>} />
      <Route path="*" element={<p className="pagina" role="alert">Esta ruta no está disponible para tu rol.</p>} />
    </Route>
  </Routes></BrowserRouter>
}

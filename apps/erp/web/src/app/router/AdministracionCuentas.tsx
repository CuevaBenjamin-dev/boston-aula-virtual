import { useEffect, useState } from 'react'
import { erp } from '../../shared/api/erp'
import type { Sesion } from '../../shared/api/sesion'
import { CredencialTemporal, type Credencial } from '../../shared/ui/CredencialTemporal'

type Cuenta = { id: string; usuario: string; tipo: string; activo: boolean; resguardo_siagie: boolean;
  cambio_clave_obligatorio: boolean; retiro_laboral: boolean; retirada: boolean }
type Listado = { cuentas: Cuenta[]; haySiguiente: boolean }
const ruta = '/administracion/cuentas'

export function AdministracionCuentas({ sesion }: { sesion: Sesion }) {
  const [busqueda, setBusqueda] = useState('')
  const [filtro, setFiltro] = useState('')
  const [pagina, setPagina] = useState(0)
  const [recarga, setRecarga] = useState(0)
  const [listado, setListado] = useState<Listado | null>(null)
  const [elegida, setElegida] = useState<Cuenta | null>(null)
  const [accion, setAccion] = useState<'estado' | 'habilitar' | 'restablecer' | 'retirar'>('estado')
  const [confirmacionRetiro, setConfirmacionRetiro] = useState('')
  const [credencial, setCredencial] = useState<Credencial | null>(null)
  const [reseteoDocente, setReseteoDocente] = useState(false)
  const [guardando, setGuardando] = useState(false)
  const [error, setError] = useState('')
  const [aviso, setAviso] = useState('')
  const [altaRrhh, setAltaRrhh] = useState(false)
  const [claveRrhh, setClaveRrhh] = useState('')

  useEffect(() => {
    let vigente = true
    void erp<Listado>(ruta + '?' + new URLSearchParams({ usuario: filtro, pagina: String(pagina) }), sesion)
      .then(datos => { if (vigente) setListado(datos) })
      .catch(e => { if (vigente) setError(e.message) })
    return () => { vigente = false }
  }, [sesion, filtro, pagina, recarga])

  async function cambiarEstado() {
    if (!elegida) return
    setGuardando(true)
    setError('')
    setAviso('')
    setCredencial(null)
    try {
      const cuenta = ruta + '/' + elegida.id
      if (accion === 'restablecer') {
        setCredencial(await erp<Credencial>(cuenta + '/clave-temporal', sesion, 'POST'))
        setReseteoDocente(elegida.tipo === 'DOCENTE')
        setAviso('Contraseña restablecida.')
      } else if (accion === 'habilitar') {
        await erp(cuenta + '/habilitar', sesion, 'POST')
        setAviso('Cuenta habilitada. Consulta la custodia SIAGIE si se emitió una contraseña.')
      } else if (accion === 'retirar') {
        await erp(cuenta + '/retiro-laboral', sesion, 'POST', { confirmacion: confirmacionRetiro })
        setAviso('Cuenta de prueba archivada. Ya puedes revisar la eliminación de la ficha en Personas.')
      } else {
        await erp(cuenta + '/estado', sesion, 'PUT', { activo: !elegida.activo })
        setAviso(elegida.activo ? 'Cuenta suspendida.' : 'Cuenta reactivada.')
      }
      setElegida(null)
      setListado(null)
      setRecarga(valor => valor + 1)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'No se pudo actualizar la cuenta.')
    } finally {
      setGuardando(false)
    }
  }

  function elegir(cuenta: Cuenta, operacion: typeof accion) {
    setCredencial(null)
    setConfirmacionRetiro('')
    setAccion(operacion)
    setElegida(cuenta)
  }

  async function crearRrhh() {
    setGuardando(true); setError(''); setAviso('')
    try {
      await erp(ruta + '/recursos-humanos', sesion, 'POST', { claveInicial: claveRrhh })
      setAltaRrhh(false)
      setAviso('Cuenta rrhhboston creada.')
      setRecarga(valor => valor + 1)
    } catch (e) {
      setError(e instanceof Error ? e.message : 'No se pudo crear la cuenta.')
    } finally { setClaveRrhh(''); setGuardando(false) }
  }

  return <div className="pagina">
    <section className="per-panel">
      <div className="per-panel-cabecera"><h3>Cuentas de Boston Identidad</h3></div>
      <div>
        {!altaRrhh && <button type="button" className="per-secundario" onClick={() => setAltaRrhh(true)}>Crear cuenta de Recursos Humanos</button>}
        {altaRrhh && <form className="per-acciones" onSubmit={e => { e.preventDefault(); void crearRrhh() }}>
          <label className="per-campo">Contraseña inicial de rrhhboston
            <input type="password" autoComplete="new-password" required minLength={12} maxLength={128}
              value={claveRrhh} onChange={e => setClaveRrhh(e.target.value)} />
          </label>
          <button className="boton-principal" disabled={guardando}>Crear cuenta</button>
          <button className="per-secundario" type="button" disabled={guardando} onClick={() => {
            setAltaRrhh(false); setClaveRrhh('')
          }}>Cancelar</button>
        </form>}
        <form className="per-acciones" onSubmit={e => {
          e.preventDefault()
          setError('')
          setListado(null)
          setFiltro(busqueda.trim())
          setPagina(0)
          setRecarga(valor => valor + 1)
        }}>
          <label className="per-campo">Usuario <input value={busqueda} onChange={e => setBusqueda(e.target.value)} maxLength={120} /></label>
          <button className="boton-principal">Buscar</button>
        </form>
        {aviso && <p role="status">{aviso}</p>}
        {credencial && <CredencialTemporal datos={credencial} cerrar={() => setCredencial(null)}
          cambioObligatorio={!reseteoDocente} copiar={reseteoDocente} />}
        {error && <p role="alert" className="per-aviso">{error}</p>}
        {elegida && <div className="per-aviso" role="group" aria-label="Confirmar cambio de estado">
          <p>¿{accion === 'retirar' ? 'Retirar' : accion === 'restablecer' ? 'Restablecer la contraseña de' : accion === 'habilitar' ? 'Habilitar' :
            elegida.activo ? 'Suspender' : 'Reactivar'} la cuenta {elegida.usuario}?</p>
          {accion === 'retirar' && <label className="per-campo">Escribe RETIRAR para archivar la cuenta de prueba
            <input autoComplete="off" value={confirmacionRetiro} onChange={e => setConfirmacionRetiro(e.target.value)} />
          </label>}
          <button className="boton-principal" disabled={guardando || (accion === 'retirar' && confirmacionRetiro !== 'RETIRAR')}
            onClick={() => void cambiarEstado()}>Confirmar</button>
          <button className="per-secundario" disabled={guardando} onClick={() => setElegida(null)}>Cancelar</button>
        </div>}
        {!listado && !error && <p role="status">Consultando cuentas…</p>}
        {listado?.cuentas.length === 0 && <p>No se encontraron cuentas.</p>}
        {listado && <div role="list">{listado.cuentas.map(cuenta => <div className="per-fila" role="listitem" key={cuenta.id}>
          <div><strong>{cuenta.usuario}</strong><small>{cuenta.tipo} · {cuenta.resguardo_siagie ? 'En resguardo' :
            cuenta.retirada ? 'Archivada' : cuenta.activo ? cuenta.cambio_clave_obligatorio ? 'Cambio de contraseña requerido' : 'Activa' : 'Suspendida'}</small></div>
          {!cuenta.retirada && cuenta.usuario !== sesion.usuario && <div>
            {!cuenta.resguardo_siagie && <button disabled={!!elegida} onClick={() => elegir(cuenta, 'estado')}>
              {cuenta.activo ? 'Suspender' : 'Reactivar'}</button>}
            {cuenta.tipo === 'ESTUDIANTE' && (cuenta.resguardo_siagie
              ? <button disabled={!!elegida} onClick={() => elegir(cuenta, 'habilitar')}>Habilitar</button>
              : <button disabled={!!elegida} onClick={() => elegir(cuenta, 'restablecer')}>Restablecer contraseña</button>)}
            {cuenta.tipo === 'DOCENTE' && <button disabled={!!elegida} onClick={() => elegir(cuenta, 'restablecer')}>Restablecer contraseña</button>}
            {cuenta.retiro_laboral && <button disabled={!!elegida} onClick={() => elegir(cuenta, 'retirar')}>Retirar cuenta docente de prueba</button>}
          </div>}
        </div>)}</div>}
        {listado && (pagina > 0 || listado.haySiguiente) && <div className="per-paginacion">
          <button disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>Anterior</button>
          <span>Página {pagina + 1}</span>
          <button disabled={!listado.haySiguiente} onClick={() => setPagina(pagina + 1)}>Siguiente</button>
        </div>}
      </div>
    </section>
  </div>
}

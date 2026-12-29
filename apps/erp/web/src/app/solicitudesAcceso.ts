import { gestionaErp, type Sesion } from '../shared/api/sesion'

export const rutaSolicitudesAcceso = '/administracion/solicitudes-acceso'
export const solicitudesAccesoActualizadas = 'bbs:solicitudes-acceso-actualizadas'
export type ConteoSolicitudes = { total: number; vencidas: number }

export function puedeGestionarSolicitudes(sesion: Sesion) {
  return gestionaErp(sesion) || sesion.rol === 'ADMINISTRADOR'
}

export function textoEsperaSuperada(vencidas: number) {
  return vencidas === 1 ? '1 solicitud superó el plazo de atención' : `${vencidas} solicitudes superaron el plazo de atención`
}

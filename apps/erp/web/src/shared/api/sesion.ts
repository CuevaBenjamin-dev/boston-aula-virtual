export interface Sesion {
  autenticado: boolean
  usuario: string | null
  rol: string | null
  csrf: string
  modulos?: string[]
}

export function gestionaErp(sesion: Sesion): boolean {
  return sesion.autenticado && ['DIRECCION','COORDINACION','RECURSOS_HUMANOS','ADMINISTRADOR'].includes(sesion.rol ?? '')
}

export function permiteModulo(sesion: Sesion, modulo: string): boolean {
  if (sesion.modulos) return sesion.modulos.includes(modulo)
  return sesion.rol === 'ADMINISTRADOR' ? modulo === 'solicitudes' : gestionaErp(sesion)
}

export async function consultarSesion(): Promise<Sesion> {
  const respuesta = await fetch('/api/erp/v1/sesion', { credentials: 'same-origin', cache: 'no-store' })
  if (!respuesta.ok) throw new Error('El servicio ERP no está disponible.')
  return respuesta.json() as Promise<Sesion>
}

export function cerrarSesion(csrf: string): void {
  const formulario = document.createElement('form')
  formulario.method = 'POST'
  formulario.action = '/logout'
  const token = document.createElement('input')
  token.type = 'hidden'
  token.name = '_csrf'
  token.value = csrf
  formulario.appendChild(token)
  document.body.appendChild(formulario)
  formulario.submit()
}

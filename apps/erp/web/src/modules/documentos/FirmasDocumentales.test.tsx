// @vitest-environment jsdom
import { cleanup, fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import type { Sesion } from '../../shared/api/sesion'
import { FirmasDocumentales } from './FirmasDocumentales'

const sesion: Sesion = { usuario: 'prueba', rol: 'COORDINACION', autenticado: true, csrf: 'prueba' }
const base = '/api/erp/v1/documentos/firmas'
const respuesta = (datos: unknown) => new Response(JSON.stringify(datos), {
  status: 200, headers: { 'Content-Type': 'application/json' },
})
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

it('registra una imagen pendiente y consulta sus versiones por la ruta privada', async () => {
  document.cookie = 'XSRF-TOKEN=prueba'
  const tutor = { id: 'pendiente', nombre: 'Tutor Sintético', origen: 'PENDIENTE', referencia: null }
  let registrado = false
  let cargado = false
  vi.stubGlobal('fetch', vi.fn((url: string, init: RequestInit) => {
    const ruta = url.slice(base.length)
    if (ruta === '/titulares' && init.method === 'GET') return respuesta(registrado ? [tutor] : [])
    if (ruta === '/titulares' && init.method === 'POST') {
      expect(JSON.parse(String(init.body))).toEqual({ origen: 'PENDIENTE', nombre: 'Tutor Sintético', referencia: null })
      registrado = true
      return respuesta(tutor)
    }
    if (ruta === '/titulares/pendiente/imagenes' && init.method === 'GET')
      return respuesta(cargado ? [{ id: 'serie', tipo: 'COMBINADA', etiqueta: 'Ensayo' }] : [])
    if (ruta === '/titulares/pendiente/imagenes' && init.method === 'POST') {
      expect(init.headers).toMatchObject({ 'X-XSRF-TOKEN': 'prueba' })
      expect((init.body as FormData).get('tipo')).toBe('COMBINADA')
      expect((init.body as FormData).get('archivo')).toBeInstanceOf(File)
      cargado = true
      return respuesta({ firmaId: 'serie' })
    }
    if (ruta === '/imagenes/serie/versiones') return respuesta([{ id: 'version', numero: 1, desde: '2030-01-01', hasta: null }])
    if (ruta === '/versiones/version/autorizaciones') return respuesta([])
    throw new Error('Ruta inesperada')
  }))

  render(<FirmasDocumentales sesion={sesion} />)
  fireEvent.click(screen.getByRole('button', { name: 'Nuevo titular' }))
  expect(screen.getByRole('option', { name: 'Dirección institucional' })).toBeTruthy()
  fireEvent.change(screen.getByLabelText('Tipo de titular'), { target: { value: 'PENDIENTE' } })
  fireEvent.change(screen.getByLabelText('Nombre para conciliar'), { target: { value: 'Tutor Sintético' } })
  fireEvent.click(screen.getByRole('button', { name: 'Registrar titular' }))
  fireEvent.click(await screen.findByRole('button', { name: 'Registrar imagen' }))
  fireEvent.change(screen.getByLabelText('Tipo de imagen'), { target: { value: 'COMBINADA' } })
  fireEvent.change(screen.getByLabelText('Etiqueta de la serie'), { target: { value: 'Ensayo' } })
  fireEvent.change(screen.getByLabelText('Vigente desde'), { target: { value: '2030-01-01' } })
  await userEvent.upload(screen.getByLabelText('PNG transparente'),
    new File(['png sintético'], 'ensayo.png', { type: 'image/png' }))
  const formulario = screen.getByLabelText('PNG transparente').closest('form')!
  fireEvent.submit(formulario)
  const versiones = await screen.findByLabelText('Versiones conservadas')
  fireEvent.change(versiones, { target: { value: 'version' } })
  expect(screen.getByText('Concilia el titular para habilitar la autorización de uso.')).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Autorizar uso de esta versión' })).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Ver imagen privada' }))
  expect(screen.getByRole('img').getAttribute('src')).toBe(base + '/versiones/version/imagen')
})

it('registra Dirección institucional sin pedir ficha y la excluye de las tutorías', async () => {
  const direccion = { id: 'direccion', nombre: 'Dirección institucional', origen: 'INSTITUCIONAL', referencia: null }
  let registrado = false
  vi.stubGlobal('fetch', vi.fn((url: string, init: RequestInit) => {
    const ruta = url.slice(base.length)
    if (ruta === '/titulares' && init.method === 'GET') return respuesta(registrado ? [direccion] : [])
    if (ruta === '/titulares' && init.method === 'POST') {
      expect(JSON.parse(String(init.body))).toEqual({ origen: 'INSTITUCIONAL' })
      registrado = true
      return respuesta(direccion)
    }
    if (ruta === '/titulares/direccion/imagenes') return respuesta([])
    if (ruta.startsWith('/tutorias?')) return respuesta({ tutorias: [], referenciaSiagie: [] })
    throw new Error('Ruta inesperada')
  }))
  render(<FirmasDocumentales sesion={{ ...sesion, rol: 'DIRECCION' }} />)
  fireEvent.click(screen.getByRole('button', { name: 'Nuevo titular' }))
  fireEvent.change(screen.getByLabelText('Tipo de titular'), { target: { value: 'INSTITUCIONAL' } })
  expect(screen.queryByLabelText('Buscar ficha por nombre o apellido')).toBeNull()
  expect(screen.queryByLabelText('Nombre para conciliar')).toBeNull()
  fireEvent.click(screen.getByRole('button', { name: 'Registrar titular' }))
  expect(await screen.findByRole('heading', { name: 'Imágenes del titular' })).toBeTruthy()
  fireEvent.click(screen.getByRole('button', { name: 'Tutorías' }))
  expect(await screen.findByText('Todavía no hay tutorías documentales para este año.')).toBeTruthy()
  expect(screen.queryByRole('option', { name: 'Dirección institucional' })).toBeNull()
  expect((screen.getByRole('button', { name: 'Guardar tutoría' }) as HTMLButtonElement).disabled).toBe(true)
})

it.each(['DIRECCION', 'COORDINACION'])('permite a %s autorizar firmas institucionales y de tutoría', async (rol) => {
  const titulares = [
    { id: 'tutora', nombre: 'Tutora de prueba', origen: 'PROVISIONAL' },
    { id: 'direccion', nombre: 'Dirección institucional', origen: 'INSTITUCIONAL' },
  ]
  vi.stubGlobal('fetch', vi.fn((url: string) => {
    const ruta = url.slice(base.length)
    if (ruta === '/titulares') return respuesta(titulares)
    if (ruta.endsWith('/imagenes')) return respuesta([{ id: ruta.split('/')[2], tipo: 'FIRMA', etiqueta: 'Ensayo' }])
    if (ruta.endsWith('/versiones')) return respuesta([{ id: ruta.split('/')[2] + '-v1', numero: 1, desde: '2026-01-01' }])
    if (ruta.startsWith('/tutorias?')) return respuesta({ tutorias: [], referenciaSiagie: [] })
    if (ruta.endsWith('/autorizaciones')) return respuesta([])
    throw new Error('Ruta inesperada')
  }))
  render(<FirmasDocumentales sesion={{ ...sesion, rol }} />)
  await screen.findByRole('option', { name: /Tutora de prueba/ })
  const titular = screen.getByLabelText('Titular registrado')
  fireEvent.change(titular, { target: { value: 'tutora' } })
  await screen.findByRole('option', { name: 'Firma · Ensayo' })
  fireEvent.change(screen.getByLabelText('Serie de imagen'), { target: { value: 'tutora' } })
  fireEvent.change(await screen.findByLabelText('Versiones conservadas'), { target: { value: 'tutora-v1' } })
  expect((screen.getByLabelText('Función') as HTMLSelectElement).value).toBe('DIRECCION')
  expect((screen.getByLabelText('Tipo documental') as HTMLInputElement).readOnly).toBe(false)
  expect(screen.getByRole('option', { name: 'Tutoría' })).toBeTruthy()
  fireEvent.change(titular, { target: { value: 'direccion' } })
  await screen.findByRole('option', { name: 'Firma · Ensayo' })
  fireEvent.change(screen.getByLabelText('Serie de imagen'), { target: { value: 'direccion' } })
  fireEvent.change(await screen.findByLabelText('Versiones conservadas'), { target: { value: 'direccion-v1' } })
  await screen.findByText('Todavía no hay autorizaciones para esta versión.')
  expect(screen.getByRole('button', { name: 'Autorizar uso de esta versión' })).toBeTruthy()
})

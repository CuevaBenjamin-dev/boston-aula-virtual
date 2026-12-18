// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import { DocumentosModulo } from './DocumentosModulo'
import type { Sesion } from '../../shared/api/sesion'

const sesion: Sesion = { autenticado: true, usuario: 'ensayo', rol: 'COORDINACION', csrf: 'ensayo' }
const base = '/api/erp/v1/documentos/siagie/lotes'
const lote = { id: 'ensayo', estado: 'RECIBIENDO', cantidad: 2, terminados: 0,
  archivos: [{ posicion: 1, estado: 'PENDIENTE' }, { posicion: 2, estado: 'ESPERANDO' }] }
const json = (valor: unknown, status = 200) => new Response(JSON.stringify(valor), {
  status, headers: { 'Content-Type': 'application/json' },
})

afterEach(() => { cleanup(); vi.unstubAllGlobals() })

it('recupera la recepción, envía solo la posición pendiente y muestra el diagnóstico', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  let recibido = false
  let iniciado = false
  const final = { ...lote, estado: 'TERMINADO', terminados: 2, archivos: [
    { posicion: 1, estado: 'REVISION', diagnostico: {
      pdf: { datos: { dni: '00123456' }, paginas: 3,
        tutor: [{ pagina: 2, ancho: 100, alto: 23, x: 10, y: 40, estado: 'ESPACIO_LIMITADO' }], direccion: [] },
      conciliacion: { estudiante: { estado: 'FALTANTE' } },
    } },
    { posicion: 2, estado: 'ERROR', diagnostico: { codigo: 'FORMATO_INVALIDO' } },
  ] }
  const fetchMock = vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return json(lote)
    if (url === base + '/configuracion-incorporacion') return json({ habilitado: true })
    if (url === base + '/ensayo/incorporaciones') return json([])
    if (url === base && init.method === 'GET') return json([])
    if (url === base + '/ensayo/archivos/2' && init.method === 'PUT') {
      recibido = true
      expect(init.body).toBeInstanceOf(File)
      expect(init.headers).toMatchObject({ 'X-XSRF-TOKEN': 'ensayo' })
      return new Response(null, { status: 204 })
    }
    if (url === base + '/ensayo') return json(iniciado ? final : {
      ...lote, archivos: lote.archivos.map(a => recibido ? { ...a, estado: 'PENDIENTE' } : a),
    })
    if (url === base + '/ensayo/diagnosticar') {
      iniciado = true
      return json({ ...lote, estado: 'PROCESANDO' }, 202)
    }
    throw new Error('Solicitud inesperada')
  })
  vi.stubGlobal('fetch', fetchMock)
  render(<DocumentosModulo sesion={sesion} />)
  await screen.findByText('Posiciones pendientes: 2.')
  fireEvent.change(screen.getByLabelText(/Selecciona los archivos pendientes/), {
    target: { files: [new File(['PDF sintético'], 'ensayo.pdf', { type: 'application/pdf' })] },
  })
  fireEvent.click(screen.getByRole('button', { name: 'Cargar y diagnosticar' }))
  await waitFor(() => expect(iniciado).toBe(true))
  await act(() => new Promise(resolve => setTimeout(resolve, 1050)))
  await screen.findByText('2 de 2 revisados')
  fireEvent.click(screen.getByRole('button', { name: 'Ver diagnóstico del PDF 1' }))
  expect(screen.getByText('00123456')).toBeTruthy()
  expect(screen.getByText('No encontrado')).toBeTruthy()
  expect(screen.getByText(/Página 2 de 3 · Espacio limitado/)).toBeTruthy()
  expect(fetchMock.mock.calls.filter(([, opts]) => opts.method === 'PUT')).toHaveLength(1)
})

it('solicita confirmación y recupera la incorporación histórica y su estado de cuenta', async () => {
  document.cookie = 'XSRF-TOKEN=ensayo'
  const confirmacion = vi.fn().mockReturnValueOnce(false).mockReturnValueOnce(true)
  vi.stubGlobal('confirm', confirmacion)
  const final = { ...lote, estado: 'TERMINADO', terminados: 2, archivos: [
    { posicion: 1, estado: 'DIAGNOSTICADO', diagnostico: {
      pdf: { datos: { anio: 2026 }, paginas: 1, tutor: [], direccion: [] },
    } },
  ] }
  const resultado = { posicion: 1, estado: 'INCORPORADO', cuentaEstudiante: 'CONFIRMADA' }
  let incorporado = false
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    if (url === base + '/activo') return json(final)
    if (url === base) return json([])
    if (url === base + '/configuracion-incorporacion') return json({ habilitado: true })
    if (url === base + '/ensayo/incorporaciones') return json(incorporado ? [resultado] : [])
    if (url === base + '/ensayo/incorporar' && init.method === 'POST') {
      incorporado = true
      return json([resultado])
    }
    throw new Error('Solicitud inesperada')
  }))
  render(<DocumentosModulo sesion={sesion} />)
  const boton = await screen.findByRole('button', { name: 'Confirmar incorporación del lote' })
  fireEvent.click(boton)
  expect(incorporado).toBe(false)
  fireEvent.click(boton)
  await screen.findByText('Incorporado al historial 2026')
  expect(screen.getByText('Cuenta de estudiante · Confirmada por Identidad')).toBeTruthy()
})

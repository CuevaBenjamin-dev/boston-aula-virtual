// @vitest-environment jsdom
import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import CertificadosTalleres from './CertificadosTalleres'
import type { Sesion } from '../../shared/api/sesion'

const sesion: Sesion = { autenticado: true, usuario: 'ensayo', rol: 'COORDINACION', csrf: 'ensayo' }
const talleres = [
  { id: 'ajedrez', nombre: 'Ajedrez', niveles: ['PRIMARIA'] },
  { id: 'robotica', nombre: 'Robótica', niveles: ['PRIMARIA'] },
]
const matricula = {
  id: 'matricula', estudiante: 'persona', nombres: 'Ana Ana Luz', apellidos: 'Salas Ponce',
  nivel: 'PRIMARIA', grado: 3, seccion: 'A', documento: '',
}
const nombreOficial = matricula.nombres + ' ' + matricula.apellidos
const nombreExcel = 'Luz Salas, Ponce Ana'
const sugerida = 'Estudiante no encontrado. Revisa las sugerencias.'
const duplicada = 'Ya existe un certificado para el estudiante, taller y periodo.'
const respuesta = (datos: unknown) => new Response(JSON.stringify(datos), {
  headers: { 'Content-Type': 'application/json' },
})
afterEach(() => { cleanup(); vi.unstubAllGlobals(); vi.restoreAllMocks() })

it('exige confirmar una sugerencia y corrige los talleres de su fila sin tocar otra carga', async () => {
  vi.stubGlobal('matchMedia', () => ({ matches: true, addEventListener() {}, removeEventListener() {} }))
  vi.stubGlobal('ResizeObserver', class { observe() {} disconnect() {} })
  Object.defineProperties(HTMLDialogElement.prototype, {
    showModal: { configurable: true, value(this: HTMLDialogElement) { this.setAttribute('open', '') } },
    close: { configurable: true, value(this: HTMLDialogElement) { this.removeAttribute('open') } },
  })
  document.cookie = 'XSRF-TOKEN=ensayo'
  const importar = vi.fn(() => respuesta(talleres.map(t => ({
    fila: 2, nombre: nombreExcel, taller: t.nombre, matricula: null, candidatos: [matricula],
    tallerId: t.id, error: sugerida, porRevisar: true, evidencias: [{ matricula: matricula.id, motivos: ["Solo en ERP: ana"] }],
  }))))
  const corregir = vi.fn((datos: unknown) => {
    expect(datos).toEqual({ anio: 2026, fila: 2, matricula: 'matricula', talleres: ['Ajedrez', 'Robótica'] })
    return respuesta(talleres.map((t, i) => ({
      fila: 2, nombre: nombreOficial, taller: t.nombre, matricula, candidatos: [matricula],
      tallerId: t.id, error: i === 0 ? duplicada : null, porRevisar: false, evidencias: [],
    })))
  })
  vi.stubGlobal('fetch', vi.fn((url: string, init?: RequestInit) => {
    const ruta = url.split('?')[0].split('certificados-talleres')[1]
    if (ruta === '/periodos') return respuesta([2026])
    if (ruta === '/talleres' || ruta === '/talleres-consulta') return respuesta(talleres)
    if (ruta === '/secciones') return respuesta([])
    if (ruta === '/importar') return importar()
    if (ruta === '/importar/corregir') return corregir(JSON.parse(String(init?.body)))
    throw new Error('Ruta inesperada ' + ruta)
  }))
  const usuario = userEvent.setup()
  render(<CertificadosTalleres sesion={sesion} />)
  await usuario.click(screen.getByRole('button', { name: 'Importar Excel' }))
  for (const archivo of ['primera.xlsx', 'segunda.xlsx']) {
    await usuario.upload(screen.getByLabelText('Archivo Excel'),
      new File(['ensayo'], archivo, { type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet' }))
    await usuario.click(screen.getByRole('button', { name: 'Revisar Excel' }))
    await screen.findByRole('table', { name: 'Revisión de Excel' })
  }
  expect(importar).toHaveBeenCalledTimes(2)
  expect((screen.getByRole('button', { name: 'Crear certificados (0)' }) as HTMLButtonElement).disabled).toBe(true)
  await usuario.click(screen.getAllByRole('button', { name: 'Revisar fila 2' })[0])
  await usuario.click(screen.getByRole('button', { name: /Descartar sugerencia/ }))
  expect(corregir).not.toHaveBeenCalled()
  await usuario.click(screen.getByRole('button', { name: 'Cancelar' }))
  await usuario.click(screen.getAllByRole('button', { name: 'Revisar fila 2' })[0])
  const form = within(screen.getByRole('form', { name: 'Revisar fila de Excel' }))
  const aplicar = form.getByRole('button', { name: 'Confirmar matrícula' }) as HTMLButtonElement
  expect(aplicar.disabled).toBe(true)
  await usuario.click(form.getByRole('button', { name: /Seleccionar a Ana Ana Luz Salas Ponce/ }))
  expect(form.getByText(/Ajedrez, Robótica/)).toBeTruthy()
  await usuario.click(aplicar)
  await screen.findByRole('button', { name: 'Crear certificados (1)' })
  const tabla = within(screen.getByRole('table', { name: 'Revisión de Excel' }))
  expect(tabla.getAllByText(nombreExcel)).toHaveLength(2)
  expect(tabla.getAllByText(nombreOficial)).toHaveLength(2)
  expect(tabla.getByText(duplicada)).toBeTruthy()
  expect(corregir).toHaveBeenCalledOnce()
})

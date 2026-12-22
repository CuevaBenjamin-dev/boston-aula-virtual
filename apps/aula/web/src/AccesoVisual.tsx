export function PortadaAcceso({ registro = false }: { registro?: boolean }) {
  const Titular = registro ? 'p' : 'h1'
  return <section className="auth-story" aria-label="Boston Bilingual School">
    <div className="auth-logo" aria-label="Boston Bilingual School, Aula Virtual">
      <div className="auth-logo-letters" aria-hidden="true"><span>B</span><span>B</span><span>S</span></div>
      <div><strong>Boston Bilingual School</strong><small>AULA VIRTUAL</small></div>
    </div>
    <div className="auth-story-copy">
      <span className="auth-kicker">BIENVENIDO A TU ESPACIO DE APRENDIZAJE</span>
      <Titular className="auth-story-titular">APRENDER<br/>ES CRECER<span>.</span></Titular>
      <p>Tu comunidad escolar, tus clases y tus logros en un solo lugar.</p>
    </div>
    <div className="auth-story-footer"><span>BOSTON BILINGUAL SCHOOL</span><span>TRUJILLO · PERÚ</span></div>
  </section>
}

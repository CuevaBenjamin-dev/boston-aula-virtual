package pe.boston.erp.documentos.infrastructure;

import jakarta.annotation.PreDestroy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import pe.boston.erp.documentos.application.LotesSiagie;
import pe.boston.erp.documentos.application.ProcesamientoLibretas;

@Component
@ConditionalOnProperty(name="bbs.documentos.siagie.worker", havingValue="true", matchIfMissing=true)
class ProcesadorSiagie {
  private final ExecutorService ejecutor = Executors.newSingleThreadExecutor();
  private final AtomicBoolean ocupado = new AtomicBoolean();
  private final LotesSiagie lotes;
  private final ProcesamientoLibretas libretas;

  ProcesadorSiagie(LotesSiagie lotes,ProcesamientoLibretas libretas) { this.lotes = lotes; this.libretas=libretas; }

  @Scheduled(fixedDelay=2000, initialDelay=5000)
  void procesar() {
    if (!ocupado.compareAndSet(false,true)) return;
    ejecutor.execute(() -> {
      try {
        for (int i = 0; i < 10 && !Thread.currentThread().isInterrupted(); i++) {
          if (!lotes.procesarUno()) break;
        }
        for (int i=0;i<4 && !Thread.currentThread().isInterrupted();i++) {
          if (!libretas.procesarUno()) break;
        }
      }
      catch (RuntimeException e) {
        LoggerFactory.getLogger(getClass()).warn("El procesador SIAGIE interrumpió un turno; se reintentará");
      } finally { ocupado.set(false); }
    });
  }

  @PreDestroy void cerrar() { ejecutor.shutdownNow(); }
}

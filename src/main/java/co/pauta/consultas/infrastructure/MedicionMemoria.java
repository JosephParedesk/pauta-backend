package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Embeddings;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Solo con el perfil «medir»: simula la ingesta (1000 pasajes de 800 caracteres) o el uso normal
 * (20 preguntas) y se queda esperando para leer la memoria del proceso.
 */
@Component
@Profile("medir")
class MedicionMemoria implements CommandLineRunner {

    private final Embeddings embeddings;
    private final String modo;

    MedicionMemoria(Embeddings embeddings, @Value("${pauta.medir.modo:ingesta}") String modo) {
        this.embeddings = embeddings;
        this.modo = modo;
    }

    @Override
    public void run(String... args) throws Exception {
        String base = "Artículo 186. Los trabajadores que hubieren prestado sus servicios durante un año tienen derecho a quince días hábiles de vacaciones remuneradas. ";
        if (modo.equals("consulta")) {
            for (int i = 0; i < 20; i++) {
                embeddings.pregunta("¿cuántos días de vacaciones me dan? " + i);
            }
        } else {
            for (int i = 0; i < 1000; i++) {
                embeddings.pasaje((base.repeat(6) + i).substring(0, 800));
            }
        }
        System.out.println("MEDIDO pid=" + ProcessHandle.current().pid());
        Thread.sleep(600_000);
    }
}

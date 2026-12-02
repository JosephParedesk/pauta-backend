package co.pauta.consultas.infrastructure;

import co.pauta.consultas.application.Embeddings;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Solo con el perfil «medir»: embebe 1000 textos de unos 800 caracteres y se queda esperando para leer la memoria. */
@Component
@Profile("medir")
class MedicionMemoria implements CommandLineRunner {

    private final Embeddings embeddings;

    MedicionMemoria(Embeddings embeddings) {
        this.embeddings = embeddings;
    }

    @Override
    public void run(String... args) throws Exception {
        String base = "Artículo 186. Los trabajadores que hubieren prestado sus servicios durante un año tienen derecho a quince días hábiles de vacaciones remuneradas. ";
        for (int i = 0; i < 1000; i++) {
            embeddings.pasaje((base.repeat(6) + i).substring(0, 800));
        }
        System.out.println("MEDIDO pid=" + ProcessHandle.current().pid());
        Thread.sleep(600_000);
    }
}

package co.pauta.consultas;

import co.pauta.consultas.application.Embeddings;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/** Embeddings deterministas sin red: cada palabra suma 1 en una dimensión elegida por su hash; el vector se normaliza. */
class EmbeddingsDePrueba implements Embeddings {

    boolean disponible = true;
    boolean fallarPregunta;
    boolean fallarPasajes;
    int pasajesEmbebidos;
    int llamadasAPasajes;

    @Override
    public boolean disponible() {
        return disponible;
    }

    @Override
    public List<float[]> pasajes(List<String> textos) {
        llamadasAPasajes++;
        if (fallarPasajes) {
            throw new IllegalStateException("Voyage respondió HTTP 429 (intento 5)");
        }
        pasajesEmbebidos += textos.size();
        return textos.stream().map(EmbeddingsDePrueba::vector).toList();
    }

    @Override
    public float[] pregunta(String texto) {
        if (fallarPregunta) {
            throw new IllegalStateException("Voyage respondió HTTP 500 (intento 1)");
        }
        return vector(texto);
    }

    @Override
    public String modelo() {
        return "prueba:1024";
    }

    static float[] vector(String texto) {
        float[] v = new float[1024];
        String limpio = Normalizer.normalize(texto.toLowerCase(Locale.ROOT), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        for (String palabra : limpio.split("[^\\p{L}\\p{N}]+")) {
            if (!palabra.isEmpty()) {
                v[Math.floorMod(palabra.hashCode(), 1024)] += 1;
            }
        }
        double norma = 0;
        for (float x : v) {
            norma += x * x;
        }
        if (norma == 0) {
            v[0] = 1;
            return v;
        }
        for (int i = 0; i < v.length; i++) {
            v[i] /= (float) Math.sqrt(norma);
        }
        return v;
    }
}

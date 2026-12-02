package co.pauta.consultas.domain;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Fusión por rango recíproco (RRF) de varias listas ordenadas de ids. */
public final class Fusion {

    private Fusion() {
    }

    /** Puntaje = suma de 1/(k+posicion), posición desde 1. Empates: gana el primero visto (primera lista primero). */
    public static List<String> rrf(List<List<String>> listas, int k, int limite) {
        Map<String, Double> puntaje = new LinkedHashMap<>(); // orden de inserción = primera aparición
        for (List<String> lista : listas) {
            for (int i = 0; i < lista.size(); i++) {
                puntaje.merge(lista.get(i), 1.0 / (k + i + 1), Double::sum);
            }
        }
        List<String> ids = new ArrayList<>(puntaje.keySet());
        ids.sort((a, b) -> Double.compare(puntaje.get(b), puntaje.get(a))); // sort estable
        return ids.subList(0, Math.min(limite, ids.size()));
    }
}

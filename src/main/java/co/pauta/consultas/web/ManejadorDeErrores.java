package co.pauta.consultas.web;

import co.pauta.consultas.application.PreguntaNoValida;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.Map;

/** Los errores antes de abrir el stream salen como JSON con un mensaje que la pantalla muestra tal cual. */
@RestControllerAdvice
public class ManejadorDeErrores {

    @ExceptionHandler(PreguntaNoValida.class)
    ResponseEntity<Map<String, Object>> pregunta(PreguntaNoValida e) {
        return error(e.getMessage());
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<Map<String, Object>> malFormado() {
        return error("La pregunta no tiene el formato esperado.");
    }

    private static ResponseEntity<Map<String, Object>> error(String mensaje) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("mensaje", mensaje, "reintentable", false));
    }
}

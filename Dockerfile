# Compila con Maven y corre solo con el JRE: la imagen final no lleva el código ni Maven.
FROM maven:3.9-eclipse-temurin-21 AS compilacion
WORKDIR /app
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
RUN mvn -q -B -DskipTests package
# Los pesos del modelo no van en git: se bajan aquí, con el hash verificado.
COPY bajar-modelo.sh .
RUN sh bajar-modelo.sh /app/modelo

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=compilacion /app/target/pauta-backend.jar app.jar
COPY --from=compilacion /app/modelo modelo
# El plan gratis de Render da 512 MB: montón chico (160m es holgado; 128m es lo mínimo que arranca), el resto lo gasta onnxruntime.
ENV JAVA_OPTS="-Xmx160m -XX:MaxMetaspaceSize=96m -XX:ReservedCodeCacheSize=32m -XX:MaxDirectMemorySize=32m -Xss256k -XX:+UseSerialGC -XX:TieredStopAtLevel=1"
EXPOSE 8080
CMD ["sh", "-c", "java $JAVA_OPTS -jar app.jar"]

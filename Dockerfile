# Packs what `gradle build` made, so the build context is the quarkus-app folder. `mise run image` does both.
# There is no RUN line on purpose: that way every processor type can be built on any machine.
FROM eclipse-temurin:25-jre-alpine

WORKDIR /opt/chunkyard
COPY lib/ lib/
COPY *.jar ./
COPY app/ app/
COPY quarkus/ quarkus/

USER 10001
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --start-interval=2s \
    CMD ["wget", "-q", "-O", "/dev/null", "http://127.0.0.1:9000/q/health/ready"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-Dchunkyard.container=true", "-Djava.util.logging.manager=org.jboss.logmanager.LogManager", "-jar", "quarkus-run.jar"]

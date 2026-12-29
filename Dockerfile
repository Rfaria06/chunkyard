# Packs what `gradle build` made, so the build context is the quarkus-app folder. `mise run image` does both.
# There is no RUN line on purpose: that way every processor type can be built on any machine.
# The Minecraft servers run on the same base image, so a computer only has to download and store it once.
FROM eclipse-temurin:25-jre

LABEL org.opencontainers.image.title="Chunkyard" \
    org.opencontainers.image.description="Runs Minecraft Java servers for a group of friends" \
    org.opencontainers.image.licenses="AGPL-3.0-or-later" \
    org.opencontainers.image.version="dev"

COPY --chmod=755 <<'EOF' /usr/local/bin/chunkyard
#!/bin/sh
# Chunkyard never runs as root. Only this script does, because the group that may use the Docker socket has another
# number on every computer, and a folder mounted at /data can belong to anyone.
if [ "$(id -u)" = 0 ]; then
    socket=/var/run/docker.sock
    groups=10001
    if [ -S "$socket" ]; then
        groups="$groups,$(stat -c %g "$socket")"
    fi
    # Backups can be on another disk, which is then mounted at /data/backups.
    for folder in /data /data/backups; do
        if [ -d "$folder" ]; then
            chown 10001:10001 "$folder" || echo "Chunkyard may not be able to write to $folder"
        fi
    done
    exec setpriv --reuid 10001 --regid 10001 --groups "$groups" --inh-caps=-all --bounding-set=-all --no-new-privs "$0"
fi
exec java -XX:MaxRAMPercentage=70 -Dchunkyard.container=true \
    -Djava.util.logging.manager=org.jboss.logmanager.LogManager -jar /opt/chunkyard/quarkus-run.jar
EOF

WORKDIR /opt/chunkyard
COPY lib/ lib/
COPY *.jar ./
COPY app/ app/
COPY quarkus/ quarkus/

EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --start-interval=2s CMD ["bash", "-c", \
    "exec 3<>/dev/tcp/127.0.0.1/9000 && printf 'GET /q/health/ready HTTP/1.0\\r\\n\\r\\n' >&3 && head -n 1 <&3 | grep -q ' 200 '"]

ENTRYPOINT ["chunkyard"]

FROM alpine:3.20

# Tools required by the sidecar and by update.sh/updater.sh running in helper containers.
RUN apk add --no-cache \
    bash \
    coreutils \
    curl \
    docker-cli \
    docker-cli-compose \
    findutils \
    grep \
    gzip \
    sed

COPY sidecar-updater.sh /usr/local/bin/sidecar-updater.sh
RUN chmod +x /usr/local/bin/sidecar-updater.sh

ENTRYPOINT ["/bin/bash", "/usr/local/bin/sidecar-updater.sh"]

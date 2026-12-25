# Build the matching upstream server release with the call-aware FCM patch.
FROM rust:1.85-bookworm AS builder

RUN apt-get update \
    && apt-get install -y --no-install-recommends git build-essential pkg-config libssl-dev libsqlite3-dev \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /src
ARG VOCECHAT_SERVER_TAG=v0.5.41
RUN git clone --depth 1 --branch "${VOCECHAT_SERVER_TAG}" \
    https://github.com/Privoce/vocechat-server-rust.git /src
COPY patches/v0.5.41-call-fcm.patch /tmp/v0.5.41-call-fcm.patch
RUN git apply --unidiff-zero /tmp/v0.5.41-call-fcm.patch \
    && cargo build --locked --release

FROM debian:bookworm-slim

RUN apt-get update \
    && apt-get install -y --no-install-recommends ca-certificates libssl3 libsqlite3-0 \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /home/vocechat-server
COPY --from=builder /src/target/release/vocechat-server ./vocechat-server
COPY --from=builder /src/config ./config
COPY --from=builder /src/build/docker/docker-entrypoint.sh /docker-entrypoint.sh
RUN chmod +x /docker-entrypoint.sh

ENV VOCECHAT_FCM_PROJECT_ID="" \
    VOCECHAT_FCM_PRIVATE_KEY="" \
    VOCECHAT_FCM_CLIENT_EMAIL="" \
    VOCECHAT_FCM_TOKEN_URI="https://oauth2.googleapis.com/token"

EXPOSE 3000
ENTRYPOINT ["/docker-entrypoint.sh"]

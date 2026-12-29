# Chunkyard

Chunkyard runs Minecraft Java servers for a group of friends, and the person hosting never has to know how a
server works.

It is at the start of its way: you can create Minecraft servers, start and stop them, use their console and send
your friends a page that explains how to join. Every server is backed up while people play, and can go back to any of
these moments with one click. Players, settings and mods come next.

## Run it

You need Docker Engine 26 or newer, or Docker Desktop, and a sign-in provider that speaks OpenID Connect, such as
Keycloak, Authelia or authentik.

1. Copy `.env.example` to `.env` and fill it in.
2. Write the client secret from your provider into `secrets/oidc-client-secret`.
3. Start it with `docker compose up -d`, and open http://localhost:8080.
4. For friends outside your home, let port 25565 through your router. Every further server uses the next port.

Your Minecraft servers go on while Chunkyard is updated or stopped.

Backups start on the same disk as your worlds. [Put them on another one](docs/configuration.md#backups) as soon as you
can.

To start servers, Chunkyard needs the Docker socket, which gives control over the whole computer. So put it behind
HTTPS if it can be reached from the internet, and keep it up to date.

[Configuration](docs/configuration.md) explains what to set up at the provider and lists every setting.

## Work on it

Install [mise](https://mise.jdx.dev) and Docker, then run `mise install` and `mise run dev`.
[Development](docs/development.md) has the rest, including how the code is organised.

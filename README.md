# Chunkyard

Chunkyard runs Minecraft Java servers for a group of friends, and the person hosting never has to know how a
server works.

It is at the start of its way: you can sign in and look around, and managing servers comes next.

## Run it

You need Docker and a sign-in provider that speaks OpenID Connect, such as Keycloak, Authelia or authentik.

1. Copy `.env.example` to `.env` and fill it in.
2. Write the client secret from your provider into `secrets/oidc-client-secret`.
3. Start it with `docker compose up -d`, and open http://localhost:8080.

[Configuration](docs/configuration.md) explains what to set up at the provider and lists every setting.

## Work on it

Install [mise](https://mise.jdx.dev) and Docker, then run `mise install` and `mise run dev`.
[Development](docs/development.md) has the rest, including how the code is organised.

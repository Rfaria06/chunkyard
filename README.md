# Chunkyard

Chunkyard runs Minecraft Java servers for a group of friends, and the person hosting never has to know how a
server works.

You name a server and start it, and send your friends a page that explains how to join. You decide who can join and what they
may do, change how it plays in plain words, and keep as many worlds as you like. Every server is backed up while people play,
and can go back to any of these moments with one click. Chunkyard also tells you whether a server is running well, and what
to do if it is not.

A server can also have plugins or mods from [Modrinth](https://modrinth.com). Chunkyard only shows what fits, brings along
what something needs, and looks for updates. It backs up the server before a change, and takes the change back if the server
does not start with it. Friends get all the mods they need in one file.

Or pick a ready-made modpack. Chunkyard installs it with everything it needs, leaves out what only works in the game of a
player, updates it as one piece, and tells your friends exactly which version to get. With a key of your own, mods and
modpacks can also come from [CurseForge](https://www.curseforge.com).

When there is a new Minecraft, Chunkyard finds out whether the server and all of its mods are ready for it, and tells you as
soon as they are. One click then moves everything together, the right Java included. If the server does not start, it goes
back on its own, and you can also undo it later.

You do not have to do everything yourself. Make a friend a helper, and they can start that server, use its console and decide
who can join. "Activity" shows who did what, and lets you undo it.

A server that you have already can move in: drop a zip of its folder, or only of a world, and Chunkyard finds out what it is.
When nobody plays on a server anymore, put it into the archive. It gives back its place on the disk, and can return years later
exactly as it was.

## Run it

You need Docker Engine 26 or newer, or Docker Desktop, and a sign-in provider that speaks OpenID Connect, such as
Keycloak, Authelia, authentik or Pocket ID.

1. Copy `compose.yaml` and `.env.example` to a folder of their own.
2. Rename `.env.example` to `.env` and fill it in.
3. Write the client secret from your provider into `secrets/oidc-client-secret`.
4. Start it with `docker compose up -d`, and open http://localhost:8080.
5. For friends outside your home, let port 25565 through your router. Every further server uses the next port, and
   the app shows which one.

To update, run `docker compose pull` and `docker compose up -d`. Your Minecraft servers go on while Chunkyard is updated
or stopped. [Every release](https://github.com/Rfaria06/chunkyard/releases) says what is new, and only the first number of
a version goes up when an update needs work from you. Before 1.0.0 it is the second.

Backups start on the same disk as your worlds. [Put them on another one](docs/configuration.md#backups) as soon as you
can.

To start servers, Chunkyard needs the Docker socket, which gives control over the whole computer. So put it behind
HTTPS if it can be reached from the internet, and keep it up to date.

[Configuration](docs/configuration.md) explains what to set up at the provider and lists every setting.

## Work on it

Install [mise](https://mise.jdx.dev) and Docker, then run `mise install` and `mise run dev`.
[Development](docs/development.md) has the rest, including how the code is organised.

## Licence

Chunkyard is free software under the [GNU Affero General Public License](LICENSE), version 3 or later. You may use, change
and share it. If others use your changed Chunkyard, also over a network, you have to offer them its source code. Set
`CHUNKYARD_SOURCE` in `mise.toml` to its address, and the app links to it.

`licenses/allowed.json` holds the licences that libraries may have, and every Chunkyard shows at `/licenses.txt` what it
is built on.

Chunkyard is not an official Minecraft product. It is not approved by or associated with Mojang or Microsoft.

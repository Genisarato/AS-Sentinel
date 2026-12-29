# AS Sentinel Web

Vue 3 and TypeScript frontend for managing AS Sentinel projects.

## Development

Start the services from the repository root with Docker Compose:

```powershell
docker compose up -d --no-deps --build web
```

`--no-deps` avoids rebuilding or restarting Core, AI, PostgreSQL, or Qdrant.
Use it when the rest of the stack is already running.

Open `http://localhost:5173`. The Vite dev server runs in Docker, watches the
mounted source files, and proxies `/api` requests to the Core service. No
host-installed Node.js or npm is needed.

The initial screen supports listing, creating, and deleting projects. Deletion
requires confirmation and removes related audit/configuration data through the
Core service's database cascade.

## Build

Run the production frontend build in the container:

```powershell
docker compose run --rm web sh -c "npm ci && npm run build"
```

# AS Sentinel Web

Vue 3 and TypeScript frontend for managing AS Sentinel projects.

## Development

Start the Core service on `http://localhost:8080`, then run:

```powershell
npm install
npm run dev
```

Open `http://localhost:5173`. Vite proxies `/api` requests to the Core service.
Set `AS_SENTINEL_CORE_URL` to override the proxy target when the frontend runs
in a container.

The initial screen supports listing, creating, and deleting projects. Deletion
requires confirmation and removes related audit/configuration data through the
Core service's database cascade.

## Build

```powershell
npm run build
```

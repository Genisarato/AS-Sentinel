export interface Project {
  id: string
  name: string
  repositoryUrl: string
  createdAt: string
}

const projectsUrl = '/api/v1/projects'

async function ensureOk(response: Response): Promise<void> {
  if (response.ok) {
    return
  }

  const detail = await response.text()
  throw new Error(detail || `Request failed with status ${response.status}`)
}

export async function listProjects(): Promise<Project[]> {
  const response = await fetch(projectsUrl)
  await ensureOk(response)
  return response.json() as Promise<Project[]>
}

export async function createProject(
  name: string,
  repositoryUrl: string,
): Promise<Project> {
  const response = await fetch(projectsUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ name, repositoryUrl }),
  })
  await ensureOk(response)
  return response.json() as Promise<Project>
}

export async function deleteProject(id: string): Promise<void> {
  const response = await fetch(`${projectsUrl}/${encodeURIComponent(id)}`, {
    method: 'DELETE',
  })
  await ensureOk(response)
}

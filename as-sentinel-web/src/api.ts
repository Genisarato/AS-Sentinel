export interface Project {
  id: string
  name: string
  repositoryUrl: string
  createdAt: string
}

export interface RepositorySource {
  id: string
  projectId: string
  repositoryUrl: string
  branch: string
  localDirectory: string | null
  status: 'CONFIGURED' | 'CLONED' | 'ERROR'
  updatedAt: string
}

export interface ScanConfig {
  id: string
  projectId: string
  extensions: string[]
  exclusions: string[]
  topKRules: number
  scoreThreshold: number
  updatedAt: string
}

export interface AuditRun {
  id: string
  projectId: string
  createdAt: string
  report: AuditReport
}

export interface AuditReport {
  directoryPath: string
  totalFilesScanned: number
  totalFilesFailed: number
  totalViolations: number
  projectCompliant: boolean
  complete: boolean
  findings: AuditFinding[]
}

export interface AuditFinding {
  filePath: string
  compliant: boolean
  violations: RuleViolation[]
}

export interface RuleViolation {
  ruleId: string
  severity: string
  reason: string
  suggestion: string
}

interface LoginResponse {
  accessToken: string
}

const projectsUrl = '/api/v1/projects'
let accessToken: string | null = null

export async function login(username: string, password: string): Promise<void> {
  const response = await fetch('/api/v1/auth/login', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  await ensureOk(response)
  const result = await response.json() as LoginResponse
  accessToken = result.accessToken
}

export function logout(): void {
  accessToken = null
}

async function ensureOk(response: Response): Promise<void> {
  if (response.ok) {
    return
  }

  const detail = await response.text()
  throw new Error(detail || `Request failed with status ${response.status}`)
}

function authHeaders(headers?: HeadersInit): Headers {
  const requestHeaders = new Headers(headers)
  if (accessToken) {
    requestHeaders.set('Authorization', `Bearer ${accessToken}`)
  }
  return requestHeaders
}

async function requestJson<T>(url: string, init: RequestInit = {}): Promise<T> {
  const response = await fetch(url, {
    ...init,
    headers: authHeaders(init.headers),
  })
  await ensureOk(response)
  return response.json() as Promise<T>
}

async function requestOptionalJson<T>(url: string): Promise<T | null> {
  const response = await fetch(url, { headers: authHeaders() })
  if (response.status === 404) {
    return null
  }
  await ensureOk(response)
  return response.json() as Promise<T>
}

export async function listProjects(): Promise<Project[]> {
  return requestJson<Project[]>(projectsUrl)
}

export async function createProject(name: string, repositoryUrl: string): Promise<Project> {
  return requestJson<Project>(projectsUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ name, repositoryUrl }),
  })
}

export async function deleteProject(id: string): Promise<void> {
  const response = await fetch(`${projectsUrl}/${encodeURIComponent(id)}`, {
    method: 'DELETE',
    headers: authHeaders(),
  })
  await ensureOk(response)
}

export async function getRepositorySource(projectId: string): Promise<RepositorySource | null> {
  return requestOptionalJson<RepositorySource>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/repository-source`,
  )
}

export async function configureRepositorySource(
  projectId: string,
  repositoryUrl: string,
  branch: string,
): Promise<RepositorySource> {
  return requestJson<RepositorySource>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/repository-source`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ repositoryUrl, branch }),
    },
  )
}

export async function synchronizeRepository(projectId: string): Promise<RepositorySource> {
  return requestJson<RepositorySource>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/repository-source/sync`,
    { method: 'POST' },
  )
}

export async function getScanConfig(projectId: string): Promise<ScanConfig | null> {
  return requestOptionalJson<ScanConfig>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/scan-config`,
  )
}

export async function configureScanConfig(
  projectId: string,
  config: Pick<ScanConfig, 'extensions' | 'exclusions' | 'topKRules' | 'scoreThreshold'>,
): Promise<ScanConfig> {
  return requestJson<ScanConfig>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/scan-config`,
    {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(config),
    },
  )
}

export async function runConfiguredAudit(projectId: string): Promise<AuditRun> {
  return requestJson<AuditRun>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/audits/configured`,
    { method: 'POST' },
  )
}

export async function listAudits(projectId: string): Promise<AuditRun[]> {
  return requestJson<AuditRun[]>(`${projectsUrl}/${encodeURIComponent(projectId)}/audits`)
}

export async function getAudit(projectId: string, auditId: string): Promise<AuditRun> {
  return requestJson<AuditRun>(
    `${projectsUrl}/${encodeURIComponent(projectId)}/audits/${encodeURIComponent(auditId)}`,
  )
}

<script setup lang="ts">
import { ref } from 'vue'
import {
  configureRepositorySource,
  configureScanConfig,
  createProject,
  deleteProject,
  getAudit,
  getRepositorySource,
  getScanConfig,
  listAudits,
  listProjects,
  login,
  logout,
  runConfiguredAudit,
  synchronizeRepository,
  type AuditRun,
  type Project,
  type RepositorySource,
  type ScanConfig,
} from './api'

const defaultExclusions = ['.git', '__pycache__', '.venv', 'venv', 'node_modules', 'dist', 'build', 'target']

const projects = ref<Project[]>([])
const selectedProject = ref<Project | null>(null)
const repositorySource = ref<RepositorySource | null>(null)
const scanConfig = ref<ScanConfig | null>(null)
const auditRuns = ref<AuditRun[]>([])
const selectedAudit = ref<AuditRun | null>(null)

const isAuthenticated = ref(false)
const isLoggingIn = ref(false)
const isLoading = ref(false)
const isDetailLoading = ref(false)
const isCreating = ref(false)
const isSavingRepository = ref(false)
const isSyncingRepository = ref(false)
const isSavingScanConfig = ref(false)
const isRunningAudit = ref(false)
const isLoadingAudit = ref(false)
const deletingProjectId = ref<string | null>(null)

const projectName = ref('')
const repositoryUrl = ref('')
const repositoryBranch = ref('main')
const exclusionsText = ref(defaultExclusions.join(', '))
const topKRules = ref(3)
const scoreThreshold = ref(0.35)
const username = ref('')
const password = ref('')

const loginError = ref('')
const loadError = ref('')
const actionError = ref('')
const detailError = ref('')
const repositoryError = ref('')
const repositoryMessage = ref('')
const scanConfigError = ref('')
const scanConfigMessage = ref('')
const auditError = ref('')
const auditMessage = ref('')
const reportError = ref('')

function messageFromError(error: unknown): string {
  return error instanceof Error ? error.message : 'An unexpected error occurred.'
}

function sortAudits(runs: AuditRun[]): AuditRun[] {
  return [...runs].sort((first, second) =>
    new Date(second.createdAt).getTime() - new Date(first.createdAt).getTime(),
  )
}

async function loadProjects(): Promise<void> {
  isLoading.value = true
  loadError.value = ''

  try {
    projects.value = await listProjects()
  } catch (error) {
    loadError.value = messageFromError(error)
  } finally {
    isLoading.value = false
  }
}

async function openProject(project: Project): Promise<void> {
  selectedProject.value = project
  isDetailLoading.value = true
  detailError.value = ''
  repositoryError.value = ''
  repositoryMessage.value = ''
  scanConfigError.value = ''
  scanConfigMessage.value = ''
  auditError.value = ''
  auditMessage.value = ''
  reportError.value = ''
  repositorySource.value = null
  scanConfig.value = null
  auditRuns.value = []
  selectedAudit.value = null
  repositoryUrl.value = project.repositoryUrl
  repositoryBranch.value = 'main'
  exclusionsText.value = defaultExclusions.join(', ')
  topKRules.value = 3
  scoreThreshold.value = 0.35

  try {
    const [source, config, runs] = await Promise.all([
      getRepositorySource(project.id),
      getScanConfig(project.id),
      listAudits(project.id),
    ])
    repositorySource.value = source
    if (source) {
      repositoryUrl.value = source.repositoryUrl
      repositoryBranch.value = source.branch
    }
    scanConfig.value = config
    if (config) {
      exclusionsText.value = config.exclusions.join(', ')
      topKRules.value = config.topKRules
      scoreThreshold.value = config.scoreThreshold
    }
    auditRuns.value = sortAudits(runs)
  } catch (error) {
    detailError.value = messageFromError(error)
  } finally {
    isDetailLoading.value = false
  }
}

function backToProjects(): void {
  selectedProject.value = null
  selectedAudit.value = null
  detailError.value = ''
}

async function submitProject(): Promise<void> {
  actionError.value = ''
  isCreating.value = true

  try {
    const project = await createProject(projectName.value.trim(), repositoryUrl.value.trim())
    projects.value = [project, ...projects.value]
    projectName.value = ''
    repositoryUrl.value = ''
    await openProject(project)
  } catch (error) {
    actionError.value = messageFromError(error)
  } finally {
    isCreating.value = false
  }
}

async function submitLogin(): Promise<void> {
  loginError.value = ''
  isLoggingIn.value = true

  try {
    await login(username.value.trim(), password.value)
    isAuthenticated.value = true
    password.value = ''
    await loadProjects()
  } catch (error) {
    loginError.value = messageFromError(error)
  } finally {
    isLoggingIn.value = false
  }
}

function signOut(): void {
  logout()
  isAuthenticated.value = false
  projects.value = []
  selectedProject.value = null
  selectedAudit.value = null
  username.value = ''
  password.value = ''
}

async function removeProject(project: Project): Promise<void> {
  const confirmed = window.confirm(
    `Delete "${project.name}" and all of its audit data? This cannot be undone.`,
  )

  if (!confirmed) {
    return
  }

  actionError.value = ''
  deletingProjectId.value = project.id

  try {
    await deleteProject(project.id)
    projects.value = projects.value.filter(({ id }) => id !== project.id)
    if (selectedProject.value?.id === project.id) {
      backToProjects()
    }
  } catch (error) {
    actionError.value = messageFromError(error)
  } finally {
    deletingProjectId.value = null
  }
}

async function saveRepository(): Promise<void> {
  if (!selectedProject.value) {
    return
  }
  repositoryError.value = ''
  repositoryMessage.value = ''
  isSavingRepository.value = true

  try {
    repositorySource.value = await configureRepositorySource(
      selectedProject.value.id,
      repositoryUrl.value.trim(),
      repositoryBranch.value.trim(),
    )
    repositoryMessage.value = 'Repository settings saved.'
  } catch (error) {
    repositoryError.value = messageFromError(error)
  } finally {
    isSavingRepository.value = false
  }
}

async function syncRepository(): Promise<void> {
  if (!selectedProject.value || !repositorySource.value) {
    return
  }
  repositoryError.value = ''
  repositoryMessage.value = ''
  isSyncingRepository.value = true

  try {
    repositorySource.value = await synchronizeRepository(selectedProject.value.id)
    repositoryMessage.value = 'Repository synchronized successfully.'
  } catch (error) {
    repositoryError.value = messageFromError(error)
  } finally {
    isSyncingRepository.value = false
  }
}

async function saveScanConfig(): Promise<void> {
  if (!selectedProject.value) {
    return
  }
  scanConfigError.value = ''
  scanConfigMessage.value = ''
  isSavingScanConfig.value = true

  try {
    const exclusions = exclusionsText.value
      .split(/[,\n]/)
      .map((item) => item.trim())
      .filter(Boolean)
    scanConfig.value = await configureScanConfig(selectedProject.value.id, {
      extensions: ['.py'],
      exclusions,
      topKRules: topKRules.value,
      scoreThreshold: scoreThreshold.value,
    })
    scanConfigMessage.value = 'Scan settings saved.'
  } catch (error) {
    scanConfigError.value = messageFromError(error)
  } finally {
    isSavingScanConfig.value = false
  }
}

async function runAudit(): Promise<void> {
  if (!selectedProject.value) {
    return
  }
  auditError.value = ''
  auditMessage.value = ''
  isRunningAudit.value = true

  try {
    const audit = await runConfiguredAudit(selectedProject.value.id)
    auditRuns.value = sortAudits([audit, ...auditRuns.value.filter(({ id }) => id !== audit.id)])
    selectedAudit.value = audit
    auditMessage.value = audit.report.complete
      ? 'Audit completed and saved to history.'
      : 'Audit saved, but some files could not be analyzed.'
  } catch (error) {
    auditError.value = messageFromError(error)
  } finally {
    isRunningAudit.value = false
  }
}

async function viewAudit(audit: AuditRun): Promise<void> {
  if (!selectedProject.value) {
    return
  }
  reportError.value = ''
  isLoadingAudit.value = true

  try {
    selectedAudit.value = await getAudit(selectedProject.value.id, audit.id)
  } catch (error) {
    reportError.value = messageFromError(error)
  } finally {
    isLoadingAudit.value = false
  }
}

function formatDate(value: string): string {
  const date = new Date(value)

  if (Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }

  return new Intl.DateTimeFormat('en', {
    dateStyle: 'medium',
    timeStyle: 'short',
  }).format(date)
}

</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <a class="brand" href="/" aria-label="AS Sentinel home">
        <span class="brand-mark">AS</span>
        <span>Sentinel</span>
      </a>
      <span class="topbar-label">Architecture &amp; Security</span>
      <button v-if="isAuthenticated" class="sign-out-button" type="button" @click="signOut">
        Sign out
      </button>
    </header>

    <main v-if="!isAuthenticated" class="page login-page">
      <section class="panel login-panel" aria-labelledby="login-title">
        <div class="panel-heading">
          <div>
            <p class="eyebrow">SECURE WORKSPACE</p>
            <h2 id="login-title">Sign in</h2>
          </div>
          <span class="brand-mark" aria-hidden="true">AS</span>
        </div>
        <p class="form-intro">Sign in with an account provided by your administrator.</p>
        <form class="project-form" @submit.prevent="submitLogin">
          <label for="username">Username</label>
          <input
            id="username"
            v-model="username"
            name="username"
            type="text"
            autocomplete="username"
            required
          />

          <label for="password">Password</label>
          <input
            id="password"
            v-model="password"
            name="password"
            type="password"
            autocomplete="current-password"
            required
          />

          <p v-if="loginError" class="form-error" role="alert">{{ loginError }}</p>
          <button class="primary-button" type="submit" :disabled="isLoggingIn">
            {{ isLoggingIn ? 'Signing in…' : 'Sign in' }}
          </button>
        </form>
      </section>
    </main>

    <main v-else class="page">
      <template v-if="!selectedProject">
        <section class="page-intro">
          <p class="eyebrow">WORKSPACE / PROJECTS</p>
          <div class="intro-row">
            <div>
              <h1>Projects</h1>
              <p class="intro-copy">Connect a repository and keep its audit history in one place.</p>
            </div>
            <div class="project-total" aria-label="Total projects">
              <strong>{{ projects.length.toString().padStart(2, '0') }}</strong>
              <span>projects</span>
            </div>
          </div>
        </section>

        <div class="content-grid">
          <section class="panel project-panel" aria-labelledby="project-list-title">
            <div class="panel-heading">
              <div>
                <p class="eyebrow">YOUR WORKSPACE</p>
                <h2 id="project-list-title">All projects</h2>
              </div>
              <span class="count-pill">{{ projects.length }}</span>
            </div>

            <div v-if="isLoading" class="state-message" role="status">
              <span class="loader" aria-hidden="true"></span>
              Loading projects…
            </div>

            <div v-else-if="loadError" class="state-message error-message" role="alert">
              <p>We couldn't load your projects.</p>
              <p class="error-detail">{{ loadError }}</p>
              <button class="text-button" type="button" @click="loadProjects">Try again</button>
            </div>

            <div v-else-if="projects.length === 0" class="state-message empty-state">
              <span class="empty-mark" aria-hidden="true">+</span>
              <h3>No projects yet</h3>
              <p>Add a repository to start your first architecture and security audit.</p>
            </div>

            <ul v-else class="project-list">
              <li v-for="project in projects" :key="project.id" class="project-item">
                <div class="project-avatar" aria-hidden="true">
                  {{ project.name.slice(0, 2).toUpperCase() }}
                </div>
                <div class="project-info">
                  <button class="project-open-button" type="button" @click="openProject(project)">
                    {{ project.name }}
                  </button>
                  <p class="repository-url" :title="project.repositoryUrl">
                    {{ project.repositoryUrl }}
                  </p>
                  <p class="project-date">Added {{ formatDate(project.createdAt) }}</p>
                </div>
                <button
                  class="delete-button"
                  type="button"
                  :disabled="deletingProjectId === project.id"
                  :aria-label="`Delete ${project.name}`"
                  @click="removeProject(project)"
                >
                  {{ deletingProjectId === project.id ? 'Deleting…' : 'Delete' }}
                </button>
              </li>
            </ul>
          </section>

          <aside class="panel create-panel" aria-labelledby="create-title">
            <div class="panel-heading">
              <div>
                <p class="eyebrow">GET STARTED</p>
                <h2 id="create-title">Add a project</h2>
              </div>
              <span class="add-mark" aria-hidden="true">+</span>
            </div>
            <p class="form-intro">Register a repository to organize its audits and scan settings.</p>

            <form class="project-form" @submit.prevent="submitProject">
              <label for="project-name">Project name</label>
              <input
                id="project-name"
                v-model="projectName"
                name="name"
                type="text"
                placeholder="e.g. Sentinel API"
                autocomplete="organization"
                maxlength="255"
                required
              />

              <label for="new-repository-url">Repository URL</label>
              <input
                id="new-repository-url"
                v-model="repositoryUrl"
                name="repositoryUrl"
                type="url"
                placeholder="https://github.com/org/repository"
                autocomplete="url"
                maxlength="255"
                required
              />

              <p v-if="actionError" class="form-error" role="alert">{{ actionError }}</p>

              <button class="primary-button" type="submit" :disabled="isCreating">
                <span aria-hidden="true">+</span>
                {{ isCreating ? 'Adding project…' : 'Add project' }}
              </button>
            </form>

            <p class="privacy-note">
              Repository access is only used when you choose to sync or run an audit.
            </p>
          </aside>
        </div>
      </template>

      <template v-else>
        <section class="page-intro detail-intro">
          <button class="text-button back-button" type="button" @click="backToProjects">
            ← All projects
          </button>
          <p class="eyebrow">PROJECT / AUDIT WORKSPACE</p>
          <div class="intro-row">
            <div>
              <h1>{{ selectedProject.name }}</h1>
              <p class="intro-copy">Configure the repository, choose scan settings, and review audit runs.</p>
            </div>
            <span v-if="repositorySource" class="status-pill" :class="`status-${repositorySource.status.toLowerCase()}`">
              {{ repositorySource.status }}
            </span>
          </div>
        </section>

        <div v-if="isDetailLoading" class="panel state-message" role="status">
          <span class="loader" aria-hidden="true"></span>
          Loading project workspace…
        </div>

        <div v-else>
          <p v-if="detailError" class="form-error workspace-error" role="alert">{{ detailError }}</p>

          <div class="detail-grid">
            <section class="panel detail-panel" aria-labelledby="repository-title">
              <div class="panel-heading">
                <div>
                  <p class="eyebrow">SOURCE</p>
                  <h2 id="repository-title">Repository</h2>
                </div>
                <span class="add-mark" aria-hidden="true">↗</span>
              </div>
              <form class="project-form" @submit.prevent="saveRepository">
                <label for="repository-source-url">HTTPS repository URL</label>
                <input
                  id="repository-source-url"
                  v-model="repositoryUrl"
                  type="url"
                  placeholder="https://github.com/org/repository"
                  maxlength="255"
                  required
                />
                <label for="repository-branch">Branch</label>
                <input
                  id="repository-branch"
                  v-model="repositoryBranch"
                  type="text"
                  placeholder="main"
                  maxlength="255"
                  required
                />
                <p class="form-hint">Only public repositories on supported Git hosts are currently available.</p>
                <p v-if="repositoryError" class="form-error" role="alert">{{ repositoryError }}</p>
                <p v-if="repositoryMessage" class="form-success" role="status">{{ repositoryMessage }}</p>
                <div class="button-row">
                  <button class="primary-button" type="submit" :disabled="isSavingRepository">
                    {{ isSavingRepository ? 'Saving…' : 'Save repository' }}
                  </button>
                  <button
                    class="secondary-button"
                    type="button"
                    :disabled="!repositorySource || isSyncingRepository"
                    @click="syncRepository"
                  >
                    {{ isSyncingRepository ? 'Syncing…' : 'Sync now' }}
                  </button>
                </div>
                <p v-if="repositorySource?.localDirectory" class="form-hint workspace-path">
                  Workspace: <code>{{ repositorySource.localDirectory }}</code>
                </p>
              </form>
            </section>

            <section class="panel detail-panel" aria-labelledby="scan-config-title">
              <div class="panel-heading">
                <div>
                  <p class="eyebrow">ANALYSIS</p>
                  <h2 id="scan-config-title">Scan settings</h2>
                </div>
                <span class="count-pill">Python</span>
              </div>
              <form class="project-form" @submit.prevent="saveScanConfig">
                <label for="scan-extensions">File types</label>
                <input id="scan-extensions" value=".py" type="text" disabled />
                <p class="form-hint">The current scanner supports Python files.</p>

                <label for="scan-exclusions">Excluded paths</label>
                <textarea
                  id="scan-exclusions"
                  v-model="exclusionsText"
                  rows="3"
                  placeholder=".git, .venv, build"
                ></textarea>

                <div class="field-row">
                  <div>
                    <label for="top-k-rules">Rules to retrieve</label>
                    <input
                      id="top-k-rules"
                      v-model.number="topKRules"
                      type="number"
                      min="1"
                      max="10"
                      required
                    />
                  </div>
                  <div>
                    <label for="score-threshold">Match threshold</label>
                    <input
                      id="score-threshold"
                      v-model.number="scoreThreshold"
                      type="number"
                      min="0"
                      max="1"
                      step="0.05"
                      required
                    />
                  </div>
                </div>

                <p v-if="scanConfigError" class="form-error" role="alert">{{ scanConfigError }}</p>
                <p v-if="scanConfigMessage" class="form-success" role="status">{{ scanConfigMessage }}</p>
                <button class="primary-button" type="submit" :disabled="isSavingScanConfig">
                  {{ isSavingScanConfig ? 'Saving…' : 'Save scan settings' }}
                </button>
              </form>
            </section>
          </div>

          <section class="panel audit-action-panel" aria-labelledby="run-audit-title">
            <div>
              <p class="eyebrow">ON-DEMAND</p>
              <h2 id="run-audit-title">Run an audit</h2>
              <p class="form-hint">
                The configured audit synchronizes the repository first, then scans it with the saved settings.
              </p>
            </div>
            <div class="audit-action">
              <p v-if="auditError" class="form-error" role="alert">{{ auditError }}</p>
              <p v-if="auditMessage" class="form-success" role="status">{{ auditMessage }}</p>
              <button
                class="primary-button"
                type="button"
                :disabled="!repositorySource || !scanConfig || isRunningAudit"
                @click="runAudit"
              >
                {{ isRunningAudit ? 'Synchronizing and auditing…' : 'Sync & run audit' }}
              </button>
              <p v-if="!repositorySource || !scanConfig" class="form-hint">
                Save repository and scan settings before starting.
              </p>
            </div>
          </section>

          <div class="history-grid">
            <section class="panel history-panel" aria-labelledby="audit-history-title">
              <div class="panel-heading">
                <div>
                  <p class="eyebrow">PAST RUNS</p>
                  <h2 id="audit-history-title">Audit history</h2>
                </div>
                <span class="count-pill">{{ auditRuns.length }}</span>
              </div>
              <div v-if="auditRuns.length === 0" class="state-message empty-state history-empty">
                <h3>No audits yet</h3>
                <p>Run a configured audit to see reports and findings here.</p>
              </div>
              <ul v-else class="history-list">
                <li v-for="audit in auditRuns" :key="audit.id">
                  <button
                    class="history-entry"
                    :class="{ 'history-entry-selected': selectedAudit?.id === audit.id }"
                    type="button"
                    @click="viewAudit(audit)"
                  >
                    <span class="history-entry-top">
                      <strong>{{ formatDate(audit.createdAt) }}</strong>
                      <span
                        class="status-pill"
                        :class="audit.report.complete && audit.report.projectCompliant ? 'status-cloned' : 'status-error'"
                      >
                        {{ !audit.report.complete ? 'Incomplete' : audit.report.projectCompliant ? 'Compliant' : 'Findings' }}
                      </span>
                    </span>
                    <span class="history-entry-summary">
                      {{ audit.report.totalFilesScanned }} files ·
                      {{ audit.report.totalFilesFailed }} failed ·
                      {{ audit.report.totalViolations }} violations
                    </span>
                  </button>
                </li>
              </ul>
            </section>

            <section class="panel report-panel" aria-labelledby="audit-report-title">
              <div class="panel-heading">
                <div>
                  <p class="eyebrow">RESULTS</p>
                  <h2 id="audit-report-title">Audit report</h2>
                </div>
                <span
                  v-if="selectedAudit"
                  class="status-pill"
                  :class="selectedAudit.report.complete && selectedAudit.report.projectCompliant ? 'status-cloned' : 'status-error'"
                >
                  {{ !selectedAudit.report.complete ? 'Incomplete' : selectedAudit.report.projectCompliant ? 'Compliant' : 'Findings' }}
                </span>
              </div>

              <div v-if="isLoadingAudit" class="state-message" role="status">
                <span class="loader" aria-hidden="true"></span>
                Loading report…
              </div>
              <div v-else-if="reportError" class="state-message error-message" role="alert">
                {{ reportError }}
              </div>
              <div v-else-if="!selectedAudit" class="state-message empty-state">
                <h3>Select an audit</h3>
                <p>Choose a run from the history to inspect its findings.</p>
              </div>
              <div v-else class="report-content">
                <div class="report-summary">
                  <div>
                    <span>Files scanned</span>
                    <strong>{{ selectedAudit.report.totalFilesScanned }}</strong>
                  </div>
                  <div>
                    <span>Files failed</span>
                    <strong>{{ selectedAudit.report.totalFilesFailed }}</strong>
                  </div>
                  <div>
                    <span>Violations</span>
                    <strong>{{ selectedAudit.report.totalViolations }}</strong>
                  </div>
                  <div class="report-date">
                    <span>Finished</span>
                    <strong>{{ formatDate(selectedAudit.createdAt) }}</strong>
                  </div>
                </div>
                <p class="form-hint report-directory">
                  Scanned: <code>{{ selectedAudit.report.directoryPath }}</code>
                </p>
                <p v-if="!selectedAudit.report.complete" class="form-error" role="alert">
                  This audit is incomplete. Review the analysis errors below and rerun after fixing them.
                </p>
                <div v-if="selectedAudit.report.findings.length === 0" class="compliant-message">
                  No findings were reported for this run.
                </div>
                <ul v-else class="finding-list">
                  <li
                    v-for="finding in selectedAudit.report.findings"
                    :key="finding.filePath"
                    class="finding-item"
                  >
                    <div class="finding-heading">
                      <code>{{ finding.filePath === '[project]' ? 'Project-wide checks' : finding.filePath }}</code>
                      <span>
                        {{ finding.violations.some(({ ruleId }) => ruleId === 'ANALYSIS_ERROR')
                          ? 'Could not analyze'
                          : finding.compliant
                            ? 'Compliant'
                            : `${finding.violations.length} findings` }}
                      </span>
                    </div>
                    <ul v-if="finding.violations.length" class="violation-list">
                      <li v-for="(violation, index) in finding.violations" :key="`${violation.ruleId}-${index}`">
                        <div class="violation-meta">
                          <strong>{{ violation.ruleId }}</strong>
                          <span>{{ violation.severity }}</span>
                        </div>
                        <p>{{ violation.reason }}</p>
                        <p class="violation-suggestion"><strong>Suggestion:</strong> {{ violation.suggestion }}</p>
                      </li>
                    </ul>
                  </li>
                </ul>
              </div>
            </section>
          </div>
        </div>
      </template>

      <footer class="page-footer">
        <span class="footer-dot" aria-hidden="true"></span>
        <span>AS Sentinel</span>
        <span class="footer-separator">·</span>
        <span>Architecture &amp; security workspace</span>
      </footer>
    </main>
  </div>
</template>

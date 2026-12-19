<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { createProject, deleteProject, listProjects, type Project } from './api'

const projects = ref<Project[]>([])
const isLoading = ref(true)
const isCreating = ref(false)
const deletingProjectId = ref<string | null>(null)
const projectName = ref('')
const repositoryUrl = ref('')
const loadError = ref('')
const actionError = ref('')

function messageFromError(error: unknown): string {
  return error instanceof Error ? error.message : 'An unexpected error occurred.'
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

async function submitProject(): Promise<void> {
  actionError.value = ''
  isCreating.value = true

  try {
    const project = await createProject(projectName.value.trim(), repositoryUrl.value.trim())
    projects.value = [project, ...projects.value]
    projectName.value = ''
    repositoryUrl.value = ''
  } catch (error) {
    actionError.value = messageFromError(error)
  } finally {
    isCreating.value = false
  }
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
  } catch (error) {
    actionError.value = messageFromError(error)
  } finally {
    deletingProjectId.value = null
  }
}

function formatDate(value: string): string {
  const date = new Date(value)

  if (Number.isNaN(date.getTime())) {
    return 'Date unavailable'
  }

  return new Intl.DateTimeFormat('en', { dateStyle: 'medium' }).format(date)
}

onMounted(() => {
  void loadProjects()
})
</script>

<template>
  <div class="app-shell">
    <header class="topbar">
      <a class="brand" href="/" aria-label="AS Sentinel home">
        <span class="brand-mark">AS</span>
        <span>Sentinel</span>
      </a>
      <span class="topbar-label">Architecture &amp; Security</span>
    </header>

    <main class="page">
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
                <h3>{{ project.name }}</h3>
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

            <label for="repository-url">Repository URL</label>
            <input
              id="repository-url"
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

      <footer class="page-footer">
        <span class="footer-dot" aria-hidden="true"></span>
        <span>AS Sentinel</span>
        <span class="footer-separator">·</span>
        <span>Architecture &amp; security workspace</span>
      </footer>
    </main>
  </div>
</template>

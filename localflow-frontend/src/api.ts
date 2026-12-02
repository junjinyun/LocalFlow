import type {
  AgentRun, AgentRunProgress, AgentRunSummary, ApiResponse, ChatMessage, ExecutionMode, FileAnalysis, FileContent, FileSyncResult,
  GitHubProjectImport, MemoryCandidate, MemoryCandidateExtractionHistory, MemoryType, Project, ProjectFile, ProjectMemory, ProjectSettings, ProjectValidationPreview,
  AuthSession, Provider, ProviderType, User, ValidationCommandResult,
} from './types'

const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/$/, '')
const TOKEN_KEY = 'localflow.accessToken'

const token = () => window.localStorage.getItem(TOKEN_KEY)
const authorizationHeaders = (): Record<string, string> => {
  const value = token()
  return value ? { Authorization: `Bearer ${value}` } : {}
}

export class ApiError extends Error {
  code?: string
  constructor(message: string, code?: string) {
    super(message)
    this.code = code
  }
}

function apiError(body: any, status: number) {
  const validation = body?.errors
    ?.map((item: { field: string; message: string }) => `${item.field}: ${item.message}`)
    .join('\n')
  return new ApiError(validation || body?.message || `요청 처리에 실패했습니다. (${status})`, body?.code)
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const headers = new Headers(init?.headers)
  if (!(init?.body instanceof FormData)) headers.set('Content-Type', 'application/json')
  const accessToken = token()
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`)
  const response = await fetch(`${API_BASE}${path}`, {
    ...init,
    headers,
  })
  const body = await response.json().catch(() => null)
  if (!response.ok || !body?.success) {
    throw apiError(body, response.status)
  }
  return (body as ApiResponse<T>).data
}

async function download(path: string, fallbackName: string) {
  const response = await fetch(`${API_BASE}${path}`, { headers: authorizationHeaders() })
  if (!response.ok) {
    const body = await response.json().catch(() => null)
    throw apiError(body, response.status)
  }
  const disposition = response.headers.get('Content-Disposition') ?? ''
  const encodedName = disposition.match(/filename\*=UTF-8''([^;]+)/i)?.[1]
  const fileName = encodedName ? decodeURIComponent(encodedName) : fallbackName
  const url = URL.createObjectURL(await response.blob())
  const anchor = document.createElement('a')
  anchor.href = url
  anchor.download = fileName
  document.body.appendChild(anchor)
  anchor.click()
  anchor.remove()
  URL.revokeObjectURL(url)
}

export const api = {
  auth: {
    hasToken: () => Boolean(token()),
    setToken: (value: string) => window.localStorage.setItem(TOKEN_KEY, value),
    clearToken: () => window.localStorage.removeItem(TOKEN_KEY),
    register: (email: string, displayName: string, password: string) => request<AuthSession>('/api/auth/register', {
      method: 'POST', body: JSON.stringify({ email, displayName, password }),
    }),
    login: (email: string, password: string) => request<AuthSession>('/api/auth/login', {
      method: 'POST', body: JSON.stringify({ email, password }),
    }),
    me: () => request<User>('/api/auth/me'),
  },
  projects: {
    list: () => request<Project[]>('/api/projects'),
    get: (id: string) => request<Project>(`/api/projects/${id}`),
    create: (name: string, description: string) => request<Project>('/api/projects', {
      method: 'POST', body: JSON.stringify({ name, description: description || null }),
    }),
    importGitHub: (name: string, description: string, repositoryUrl: string, branch: string) =>
      request<GitHubProjectImport>('/api/projects/imports/github', {
        method: 'POST', body: JSON.stringify({
          name, description: description || null, repositoryUrl, branch: branch || null,
        }),
      }),
    update: (id: string, name: string, description: string) => request<Project>(`/api/projects/${id}`, {
      method: 'PUT', body: JSON.stringify({ name, description: description || null }),
    }),
    remove: (id: string) => request<void>(`/api/projects/${id}`, { method: 'DELETE' }),
    settings: (id: string) => request<ProjectSettings>(`/api/projects/${id}/settings`),
    updateSettings: (id: string, settings: Omit<ProjectSettings, 'projectId' | 'updatedAt'>) =>
      request<ProjectSettings>(`/api/projects/${id}/settings`, { method: 'PUT', body: JSON.stringify(settings) }),
  },
  files: {
    list: (projectId: string) => request<ProjectFile[]>(`/api/projects/${projectId}/files`),
    content: (projectId: string, fileId: string) => request<FileContent>(`/api/projects/${projectId}/files/${fileId}/content`),
    analysis: (projectId: string, fileId: string) => request<FileAnalysis>(`/api/projects/${projectId}/files/${fileId}/analysis`),
    sync: (projectId: string, files: File[], fullSync: boolean, scopedSync: boolean,
      scopePaths: string[], forceReindex: boolean,
      onProgress?: (percent: number) => void) => {
      const form = new FormData()
      const relativePaths = files.map(file => file.webkitRelativePath || file.name)
      files.forEach(file => form.append('files', file, file.name))
      form.append('manifest', new Blob(
        [JSON.stringify({ relativePaths, scopedSync, scopePaths })],
        { type: 'application/json' },
      ))
      const query = new URLSearchParams({ fullSync: String(fullSync), forceReindex: String(forceReindex) })
      return new Promise<FileSyncResult>((resolve, reject) => {
        const xhr = new XMLHttpRequest()
        xhr.open('PUT', `${API_BASE}/api/projects/${projectId}/files/sync?${query}`)
        const accessToken = token()
        if (accessToken) xhr.setRequestHeader('Authorization', `Bearer ${accessToken}`)
        xhr.responseType = 'json'
        xhr.upload.onprogress = event => {
          if (event.lengthComputable) onProgress?.(Math.min(100, Math.round((event.loaded / event.total) * 100)))
        }
        xhr.onload = () => {
          const body = xhr.response
          if (xhr.status >= 200 && xhr.status < 300 && body?.success) {
            onProgress?.(100)
            resolve((body as ApiResponse<FileSyncResult>).data)
          } else {
            reject(apiError(body, xhr.status))
          }
        }
        xhr.onerror = () => reject(new ApiError('백엔드 서버와 연결할 수 없습니다.'))
        xhr.onabort = () => reject(new ApiError('파일 업로드가 취소되었습니다.'))
        xhr.send(form)
      })
    },
    write: (projectId: string, relativePath: string, content: string, fileId?: string) =>
      request<ProjectFile>(`/api/projects/${projectId}/files${fileId ? `/${fileId}` : ''}`, {
        method: fileId ? 'PUT' : 'POST', body: JSON.stringify({ relativePath, content, approved: true }),
      }),
    move: (projectId: string, fileId: string, destinationPath: string) =>
      request<ProjectFile>(`/api/projects/${projectId}/files/${fileId}/move`, {
        method: 'POST', body: JSON.stringify({ destinationPath, approved: true }),
      }),
    remove: (projectId: string, fileId: string) =>
      request<void>(`/api/projects/${projectId}/files/${fileId}?approved=true`, { method: 'DELETE' }),
    updateTags: (projectId: string, fileId: string, addedTags: string[], excludedTags: string[]) =>
      request<ProjectFile>(`/api/projects/${projectId}/files/${fileId}/tags`, {
        method: 'PUT', body: JSON.stringify({ addedTags, excludedTags }),
      }),
    download: (projectId: string, fileId: string, fileName: string) =>
      download(`/api/projects/${projectId}/files/${fileId}/download`, fileName),
    archive: (projectId: string, projectName: string) =>
      download(`/api/projects/${projectId}/archive`, `${projectName}.zip`),
  },
  chat: {
    list: (projectId: string) => request<ChatMessage[]>(`/api/projects/${projectId}/messages`),
    create: (projectId: string, type: ChatMessage['type'], content: string) =>
      request<ChatMessage>(`/api/projects/${projectId}/messages`, { method: 'POST', body: JSON.stringify({ type, content }) }),
    remove: (projectId: string, messageId: string) =>
      request<void>(`/api/projects/${projectId}/messages/${messageId}`, { method: 'DELETE' }),
  },
  memories: {
    list: (projectId: string, activeOnly = false) => request<ProjectMemory[]>(
      `/api/projects/${projectId}/memories?activeOnly=${activeOnly}`,
    ),
    create: (projectId: string, type: MemoryType, title: string, content: string,
      globalScope: boolean, scopeTags: string[], scopeFilePatterns: string[], scopeTaskTypes: string[]) =>
      request<ProjectMemory>(`/api/projects/${projectId}/memories`, {
        method: 'POST', body: JSON.stringify({ type, title, content, globalScope, scopeTags, scopeFilePatterns, scopeTaskTypes }),
      }),
    update: (projectId: string, memory: ProjectMemory) => request<ProjectMemory>(
      `/api/projects/${projectId}/memories/${memory.id}`,
      { method: 'PUT', body: JSON.stringify({ type: memory.type, title: memory.title, content: memory.content, active: memory.active, globalScope: memory.globalScope, scopeTags: memory.scopeTags, scopeFilePatterns: memory.scopeFilePatterns, scopeTaskTypes: memory.scopeTaskTypes }) },
    ),
    remove: (projectId: string, memoryId: string) =>
      request<void>(`/api/projects/${projectId}/memories/${memoryId}`, { method: 'DELETE' }),
  },
  memoryCandidates: {
    list: (projectId: string, pendingOnly = true) => request<MemoryCandidate[]>(
      `/api/projects/${projectId}/memory-candidates?pendingOnly=${pendingOnly}`,
    ),
    extract: (projectId: string) => request<MemoryCandidate[]>(
      `/api/projects/${projectId}/memory-candidates/extract`, { method: 'POST' }),
    extractionHistory: (projectId: string) => request<MemoryCandidateExtractionHistory[]>(
      `/api/projects/${projectId}/memory-candidates/extractions`),
    approve: (projectId: string, candidateId: string, candidate: Pick<MemoryCandidate,
      'type' | 'title' | 'content' | 'globalScope' | 'scopeTags' | 'scopeFilePatterns' | 'scopeTaskTypes'>) =>
      request<ProjectMemory>(`/api/projects/${projectId}/memory-candidates/${candidateId}/approve`, {
        method: 'POST', body: JSON.stringify(candidate),
      }),
    reject: (projectId: string, candidateId: string) => request<MemoryCandidate>(
      `/api/projects/${projectId}/memory-candidates/${candidateId}/reject`, { method: 'POST' }),
  },
  runs: {
    list: (projectId: string) => request<AgentRunSummary[]>(`/api/projects/${projectId}/agent-runs`),
    active: (projectId: string) => request<AgentRun[]>(`/api/projects/${projectId}/agent-runs/active`),
    get: (projectId: string, runId: string) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs/${runId}`),
    progress: (projectId: string, runId: string) =>
      request<AgentRunProgress[]>(`/api/projects/${projectId}/agent-runs/${runId}/progress`),
    create: (projectId: string, prompt: string, executionMode: ExecutionMode, provider: ProviderType | null,
      model: string | null, sourceMessageId?: string | null) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs`, {
        method: 'POST',
        body: JSON.stringify({ prompt, executionMode, preferredGenerationProvider: provider, preferredModel: model, sourceMessageId }),
      }),
    cancel: (projectId: string, runId: string) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs/${runId}/cancel`, { method: 'POST' }),
    retry: (projectId: string, runId: string) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs/${runId}/retry`, { method: 'POST' }),
    revise: (projectId: string, runId: string, instruction: string) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs/${runId}/revise`, {
        method: 'POST', body: JSON.stringify({ instruction }),
      }),
    execute: (projectId: string, runId: string, approved = false, selectedOperationIds?: string[]) =>
      request<AgentRun>(`/api/projects/${projectId}/agent-runs/${runId}/execute`, {
        method: 'POST', body: JSON.stringify({ approved, selectedOperationIds }),
      }),
  },
  validation: {
    preview: (projectId: string) =>
      request<ProjectValidationPreview>(`/api/projects/${projectId}/validation/preview`),
    execute: (projectId: string, runId: string, commandId: string) =>
      request<ValidationCommandResult>(`/api/projects/${projectId}/validation/runs/${runId}`, {
        method: 'POST', body: JSON.stringify({ commandId, approved: true }),
      }),
  },
  providers: (refresh = false) => request<Provider[]>(`/api/ai/providers?refresh=${refresh}`),
  health: () => request<{ status: string; service: string }>('/api/health'),
}

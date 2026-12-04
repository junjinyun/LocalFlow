import { useCallback, useEffect, useMemo, useState } from 'react'
import { Bot, Brain, Files, PlaySquare, Settings, Sparkles } from 'lucide-react'
import { api } from './api'
import type { AuthSession, Project, Provider, User } from './types'
import Sidebar from './components/Sidebar'
import Modal from './components/Modal'
import WorkspaceView from './components/WorkspaceView'
import ChatView from './components/ChatView'
import MemoryView from './components/MemoryView'
import SettingsView from './components/SettingsView'
import RunsView from './components/RunsView'
import { browserNotificationsEnabled, useAgentNotifications } from './useAgentNotifications'
import AuthView from './components/AuthView'

type Tab = 'workspace' | 'chat' | 'memory' | 'settings' | 'runs'
const tabs: { key: Tab; label: string; icon: typeof Files }[] = [
  { key: 'workspace', label: '작업공간', icon: Files },
  { key: 'chat', label: '대화', icon: Bot },
  { key: 'memory', label: '기억', icon: Brain },
  { key: 'runs', label: '실행 기록', icon: PlaySquare },
  { key: 'settings', label: '설정', icon: Settings },
]

export default function App() {
  const [user, setUser] = useState<User | null>(null)
  const [authChecking, setAuthChecking] = useState(true)
  const [projects, setProjects] = useState<Project[]>([])
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [tab, setTab] = useState<Tab>('workspace')
  const [online, setOnline] = useState(false)
  const [providers, setProviders] = useState<Provider[]>([])
  const [createOpen, setCreateOpen] = useState(false)
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [repositoryUrl, setRepositoryUrl] = useState('')
  const [repositoryBranch, setRepositoryBranch] = useState('')
  const [busy, setBusy] = useState(false)
  const [toast, setToast] = useState<{ message: string; tone: 'success' | 'error' } | null>(null)
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false)
  const [browserNotifications, setBrowserNotifications] = useState(browserNotificationsEnabled)
  const [focusedRunId, setFocusedRunId] = useState<string | null>(null)

  const selected = useMemo(() => projects.find(project => project.id === selectedId) ?? null, [projects, selectedId])

  const openRun = useCallback((runId: string) => {
    setFocusedRunId(runId)
    setTab('runs')
  }, [])

  useAgentNotifications(selected, browserNotifications, openRun)

  const notify = (message: string, tone: 'success' | 'error' = 'success') => {
    setToast({ message, tone })
    window.setTimeout(() => setToast(current => current?.message === message ? null : current), 3200)
  }

  const loadProjects = async (preferId?: string) => {
    const data = await api.projects.list()
    setProjects(data)
    setSelectedId(current => preferId ?? (current && data.some(item => item.id === current) ? current : data[0]?.id ?? null))
  }

  useEffect(() => {
    if (!api.auth.hasToken()) {
      setAuthChecking(false)
      return
    }
    api.auth.me().then(setUser).catch(() => api.auth.clearToken()).finally(() => setAuthChecking(false))
  }, [])

  useEffect(() => {
    if (!user) return
    Promise.allSettled([api.health(), api.providers(), api.projects.list()]).then(results => {
      if (results[0].status === 'fulfilled') setOnline(true)
      if (results[1].status === 'fulfilled') setProviders(results[1].value)
      if (results[2].status === 'fulfilled') {
        setProjects(results[2].value)
        setSelectedId(results[2].value[0]?.id ?? null)
      } else {
        notify('백엔드 서버에 연결할 수 없습니다.', 'error')
      }
    })
  }, [user])

  const authenticated = (session: AuthSession) => {
    setUser(session.user)
    setAuthChecking(false)
  }

  const logout = () => {
    api.auth.clearToken()
    setUser(null)
    setProjects([])
    setSelectedId(null)
    setProviders([])
  }

  const createProject = async (event: React.FormEvent) => {
    event.preventDefault()
    if (!name.trim()) return
    setBusy(true)
    try {
      const imported = repositoryUrl.trim()
        ? await api.projects.importGitHub(name.trim(), description.trim(), repositoryUrl.trim(), repositoryBranch.trim())
        : null
      const project = imported?.project ?? await api.projects.create(name.trim(), description.trim())
      await loadProjects(project.id)
      setCreateOpen(false)
      setName('')
      setDescription('')
      setRepositoryUrl('')
      setRepositoryBranch('')
      setTab('workspace')
      notify(imported
        ? `GitHub 저장소에서 파일 ${imported.files.added}개를 가져왔습니다.`
        : '프로젝트를 만들었습니다.')
    } catch (error) {
      notify(error instanceof Error ? error.message : '프로젝트 생성에 실패했습니다.', 'error')
    } finally {
      setBusy(false)
    }
  }

  const updateProject = (project: Project) => {
    setProjects(current => current.map(item => item.id === project.id ? project : item))
  }

  const refreshProject = async (projectId: string) => {
    try {
      updateProject(await api.projects.get(projectId))
    } catch (error) {
      notify(error instanceof Error ? error.message : '프로젝트 정보를 갱신하지 못했습니다.', 'error')
    }
  }

  const removeProject = async (projectId: string) => {
    await loadProjects()
    if (selectedId === projectId) setTab('workspace')
  }

  if (authChecking) return <div className="auth-loading"><Sparkles size={28} /><span>사용자 정보를 확인하는 중…</span></div>
  if (!user) return <AuthView onAuthenticated={authenticated} />

  return (
    <div className={`app-shell ${sidebarCollapsed ? 'sidebar-collapsed' : ''}`}>
      <Sidebar
        projects={projects}
        selectedId={selectedId}
        online={online}
        collapsed={sidebarCollapsed}
        onSelect={setSelectedId}
        onCreate={() => setCreateOpen(true)}
        onToggle={() => setSidebarCollapsed(current => !current)}
        user={user}
        onLogout={logout}
      />
      <main className="main-area">
        {!selected ? (
          <section className="welcome">
            <div className="welcome-mark"><Sparkles size={30} /></div>
            <p className="eyebrow">LOCAL-FIRST AI WORKSPACE</p>
            <h1>프로젝트의 맥락을<br />한곳에서 이어가세요.</h1>
            <p>코드 디렉터리를 올리고, 파일·대화·규칙을 프로젝트 단위로 관리합니다.</p>
            <button className="primary-button" onClick={() => setCreateOpen(true)}>새 프로젝트 만들기</button>
          </section>
        ) : (
          <>
            <header className="project-header">
              <div>
                <div className="header-title-row"><h1>{selected.name}</h1><span className={`project-state ${selected.status.toLowerCase()}`}>{selected.status === 'READY' ? '동기화됨' : '파일 업로드 전'}</span></div>
                <p>{selected.description || '프로젝트 설명이 없습니다.'}</p>
              </div>
              <button className="secondary-button" onClick={() => api.files.archive(selected.id, selected.name).catch(error => notify(error instanceof Error ? error.message : 'ZIP 다운로드에 실패했습니다.', 'error'))}>ZIP 내보내기</button>
            </header>
            <nav className="tab-bar">
              {tabs.map(item => {
                const Icon = item.icon
                return <button key={item.key} className={tab === item.key ? 'active' : ''} onClick={() => setTab(item.key)}><Icon size={16} />{item.label}</button>
              })}
            </nav>
            <div className="view-container">
              {tab === 'workspace' && <WorkspaceView project={selected} onProjectRefresh={() => refreshProject(selected.id)} notify={notify} />}
              {tab === 'chat' && <ChatView project={selected} providers={providers} notify={notify} onOpenRun={openRun} />}
              {tab === 'memory' && <MemoryView project={selected} notify={notify} />}
              {tab === 'runs' && <RunsView project={selected} notify={notify} focusRunId={focusedRunId} onFocusHandled={() => setFocusedRunId(null)} />}
              {tab === 'settings' && <SettingsView project={selected} providers={providers} onProvidersRefreshed={setProviders} onUpdated={updateProject} onRemoved={removeProject} notify={notify} browserNotifications={browserNotifications} onBrowserNotificationsChange={setBrowserNotifications} />}
            </div>
          </>
        )}
      </main>

      {createOpen && (
        <Modal title="새 프로젝트" onClose={() => setCreateOpen(false)}>
          <form className="form-stack" onSubmit={createProject}>
            <label>프로젝트 이름<input autoFocus maxLength={100} value={name} onChange={event => setName(event.target.value)} placeholder="예: student-api" /></label>
            <label>간단한 설명<textarea maxLength={500} value={description} onChange={event => setDescription(event.target.value)} placeholder="무엇을 만드는 프로젝트인가요?" /></label>
            <label>공개 GitHub 저장소 주소 <small>선택</small><input type="url" maxLength={500} value={repositoryUrl} onChange={event => setRepositoryUrl(event.target.value)} placeholder="https://github.com/owner/repository" /></label>
            {repositoryUrl.trim() && <label>브랜치 <small>선택 · 비워 두면 기본 브랜치</small><input maxLength={200} value={repositoryBranch} onChange={event => setRepositoryBranch(event.target.value)} placeholder="예: dev" /></label>}
            {repositoryUrl.trim() && <p className="form-help">공개 저장소만 지원하며, 소스 사본을 가져온 뒤 기존 업로드와 동일하게 파일을 분석합니다.</p>}
            <div className="modal-actions"><button type="button" className="ghost-button" onClick={() => setCreateOpen(false)}>취소</button><button className="primary-button" disabled={busy || !name.trim()}>{busy ? '생성 중…' : '프로젝트 생성'}</button></div>
          </form>
        </Modal>
      )}
      {toast && <div className={`toast ${toast.tone}`}>{toast.message}</div>}
    </div>
  )
}

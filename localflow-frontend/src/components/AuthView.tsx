import { useState } from 'react'
import { Sparkles } from 'lucide-react'
import { api } from '../api'
import type { AuthSession } from '../types'

type Props = { onAuthenticated: (session: AuthSession) => void }

export default function AuthView({ onAuthenticated }: Props) {
  const [registering, setRegistering] = useState(false)
  const [email, setEmail] = useState('')
  const [displayName, setDisplayName] = useState('')
  const [password, setPassword] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  const submit = async (event: React.FormEvent) => {
    event.preventDefault()
    setBusy(true)
    setError('')
    try {
      const session = registering
        ? await api.auth.register(email.trim(), displayName.trim(), password)
        : await api.auth.login(email.trim(), password)
      api.auth.setToken(session.accessToken)
      onAuthenticated(session)
    } catch (reason) {
      setError(reason instanceof Error ? reason.message : '인증 요청에 실패했습니다.')
    } finally {
      setBusy(false)
    }
  }

  return <main className="auth-page">
    <section className="auth-card">
      <div className="auth-brand"><span><Sparkles size={22} /></span><div><strong>LocalFlow</strong><small>AI workspace</small></div></div>
      <div className="auth-copy"><p className="eyebrow">PERSONAL PROJECT WORKSPACE</p><h1>{registering ? '계정을 만들고 시작하세요.' : '다시 오신 것을 환영합니다.'}</h1><p>프로젝트 파일과 대화, 기억, 실행 기록은 로그인한 사용자별로 분리됩니다.</p></div>
      <form className="auth-form" onSubmit={submit}>
        {registering && <label>이름<input autoFocus required minLength={2} maxLength={60} value={displayName} onChange={event => setDisplayName(event.target.value)} placeholder="표시할 이름" /></label>}
        <label>이메일<input autoFocus={!registering} required type="email" maxLength={255} value={email} onChange={event => setEmail(event.target.value)} placeholder="name@example.com" /></label>
        <label>비밀번호<input required type="password" minLength={8} maxLength={72} value={password} onChange={event => setPassword(event.target.value)} placeholder="8자 이상" /></label>
        {error && <p className="auth-error">{error}</p>}
        <button className="primary-button wide" disabled={busy}>{busy ? '처리 중…' : registering ? '회원가입' : '로그인'}</button>
      </form>
      <button className="auth-switch" onClick={() => { setRegistering(current => !current); setError('') }}>{registering ? '이미 계정이 있나요? 로그인' : '처음 사용하시나요? 회원가입'}</button>
    </section>
  </main>
}

import React from 'react'

interface State { failed: boolean; error?: Error }

export class AppErrorBoundary extends React.Component<React.PropsWithChildren, State> {
  state: State = { failed: false }

  static getDerivedStateFromError(error: Error): State { return { failed: true, error } }

  componentDidCatch(error: Error, info: React.ErrorInfo) {
    console.error('SGDTS page rendering failed', error, info.componentStack)
  }

  render() {
    if (this.state.failed) {
      return <main className="grid min-h-screen place-items-center bg-slate-50 p-6"><section className="w-full max-w-lg rounded-2xl border border-rose-200 bg-white p-8 text-center shadow-sm"><p className="text-xs font-bold uppercase tracking-widest text-rose-700">Page unavailable</p><h1 className="mt-2 text-xl font-bold text-slate-900">This screen could not be displayed</h1><p className="mt-2 text-sm text-slate-600">The rest of SGDTS is protected. Reload this page to restore the screen.</p>{import.meta.env.DEV && this.state.error && <pre className="mt-4 max-h-32 overflow-auto whitespace-pre-wrap rounded bg-rose-50 p-3 text-left text-xs text-rose-900">{this.state.error.name}: {this.state.error.message}</pre>}<button className="mt-5 rounded-lg bg-slate-900 px-4 py-2 text-sm font-semibold text-white hover:bg-slate-700" onClick={() => window.location.reload()}>Reload page</button></section></main>
    }
    return this.props.children
  }
}

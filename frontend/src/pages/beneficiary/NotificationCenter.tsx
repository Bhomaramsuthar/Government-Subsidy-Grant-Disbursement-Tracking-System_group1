import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { notificationsApi } from '@/api/notifications'
import { getErrorMessage } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { useAuth } from '@/context/AuthContext'
import { formatDateTime } from '@/lib/utils'

export function NotificationCenter() {
  return <section className="space-y-4">
    <h1 className="text-2xl font-bold">Notifications</h1>
    <NotificationInbox />
  </section>
}

export function NotificationInbox({ compact = false }: { compact?: boolean }) {
  const { sessionUser, isDemoDataMode } = useAuth()
  const [page, setPage] = useState(0)
  const [unread, setUnread] = useState(false)
  const [category, setCategory] = useState('')
  const cache = useQueryClient()
  const queryKey = ['notification-inbox', sessionUser?.id]
  const count = useNotificationCount()
  const inbox = useQuery({
    queryKey: [...queryKey, page, unread, category, compact],
    queryFn: () => notificationsApi.inbox(page, unread, category || undefined, compact ? 5 : 20),
    enabled: Boolean(sessionUser) && !isDemoDataMode,
    refetchInterval: 30_000,
  })
  const read = useMutation({
    mutationFn: notificationsApi.readInbox,
    onSuccess: async () => {
      setPage(0)
      await Promise.all([
        cache.invalidateQueries({ queryKey }),
        cache.invalidateQueries({ queryKey: ['beneficiary-inbox'] }),
        cache.invalidateQueries({ queryKey: ['officer-notifications'] }),
      ])
    },
  })

  if (isDemoDataMode) return <p>Sign in to view notifications.</p>

  return <div className="space-y-4">
    {!compact && <div className="flex flex-wrap items-end gap-3">
      <label className="grid gap-1 text-sm">Category
        <select className="rounded border bg-white p-2" value={category} onChange={event => {
          setCategory(event.target.value)
          setPage(0)
        }}>
          <option value="">All categories</option>
          {['APPLICATION', 'DOCUMENTS', 'TASK', 'DEADLINE', 'VERIFICATION', 'DISTRICT', 'COMPLIANCE',
            'INTERNAL_PAYMENT', 'BATCH', 'PAYMENT', 'PLAN', 'STAGE', 'SANCTION', 'FINANCIAL', 'REPORT',
            'USER', 'OFFICER', 'SUPERVISOR',
            'RETURN_FOR_CLARIFICATION', 'REQUEST_ADDITIONAL_DOCUMENTS'].map(value =>
            <option key={value} value={value}>{value.replaceAll('_', ' ')}</option>)}
        </select>
      </label>
      <label className="flex items-center gap-2 p-2 text-sm">
        <input type="checkbox" checked={unread} onChange={event => { setUnread(event.target.checked); setPage(0) }} />
        Unread only
      </label>
      <Button size="sm" variant="outline" disabled={read.isPending || !count.data} onClick={() => read.mutate(undefined)}>
        Mark all as read
      </Button>
    </div>}
    {inbox.isPending && <LoadingSpinner />}
    {inbox.isError && <p role="alert">{getErrorMessage(inbox.error)}</p>}
    {read.isError && <p role="alert">{getErrorMessage(read.error)}</p>}
    {inbox.data?.content.length === 0 && <p className="text-sm text-slate-600">
      {unread || category ? 'No notifications match this view.' : 'You have no notifications yet.'}
    </p>}
    {inbox.data?.content.map(notice => <article key={notice.id} className="space-y-2 rounded-lg border bg-white p-3">
      <div className="flex flex-wrap justify-between gap-2">
        <h2 className="text-sm font-semibold">{notice.eventType.replaceAll('_', ' ')}</h2>
        <span className={notice.severity === 'WARNING' ? 'text-sm text-amber-800' : 'text-sm text-slate-600'}>
          {notice.severity === 'WARNING' && 'Warning · '}{notice.read ? 'Read' : 'Unread'}
        </span>
      </div>
      <p className="text-sm">{notice.message}</p>
      <div className="flex flex-wrap items-center gap-3">
        <time dateTime={notice.createdAt} className="text-xs text-slate-600">{formatDateTime(notice.createdAt)}</time>
        {notice.actionUrl && <Link className="text-sm text-blue-700 underline" to={notice.actionUrl}>View details</Link>}
        {!notice.read && <Button size="sm" variant="outline" disabled={read.isPending}
          onClick={() => read.mutate(notice.id)}>Mark as read</Button>}
      </div>
    </article>)}
    {!compact && inbox.data && (inbox.data.totalPages > 1 || page > 0) && <div className="flex items-center gap-3">
      <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
      <span>Page {page + 1}</span>
      <Button variant="outline" size="sm" disabled={page + 1 >= inbox.data.totalPages}
        onClick={() => setPage(page + 1)}>Next</Button>
    </div>}
  </div>
}

export function useNotificationCount() {
  const { sessionUser, isDemoDataMode } = useAuth()
  return useQuery({
    queryKey: ['notification-inbox', sessionUser?.id, 'unread-count'],
    queryFn: notificationsApi.unreadCount,
    enabled: Boolean(sessionUser) && !isDemoDataMode,
    refetchInterval: 30_000,
  })
}

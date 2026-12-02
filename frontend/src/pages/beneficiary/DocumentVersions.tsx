import { useState } from 'react'
import { useMutation, useQueryClient } from '@tanstack/react-query'
import { applicationDocumentsApi, type ApplicationDocument } from '@/api/applicationDocuments'
import { getErrorMessage } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { formatDateTime } from '@/lib/utils'

export function DocumentVersions({ document }: { document: ApplicationDocument }) {
  const [progress, setProgress] = useState<number>()
  const [downloadError, setDownloadError] = useState('')
  const cache = useQueryClient()
  const replace = useMutation({
    mutationFn: (file: File) => applicationDocumentsApi.replace(document.applicationId, document.id, file,
      document.documentType, '', setProgress),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey: ['application-documents', document.applicationId] })
      void cache.invalidateQueries({ queryKey: ['clarification-evidence', document.applicationId] })
    },
  })

  async function download() {
    setDownloadError('')
    try {
      await applicationDocumentsApi.open(document.applicationId, document.id, document.fileName)
    } catch (failure) {
      setDownloadError(getErrorMessage(failure))
    }
  }

  return <article className="space-y-2 py-3 text-sm">
    <div className="flex flex-wrap items-start justify-between gap-2">
      <div>
        <p className="font-semibold">{document.fileName}</p>
        <p className="text-slate-600">{document.documentType} · Version {document.versionNumber} · {document.reviewStatus.replaceAll('_', ' ').toLowerCase()}</p>
        <p className="text-xs text-slate-500">Uploaded {formatDateTime(document.uploadedAt)}</p>
        {document.rejectionReason && <p className="mt-1 text-rose-700">{document.rejectionReason}</p>}
      </div>
      <button className="font-semibold text-blue-700 underline" onClick={() => void download()}>Download</button>
    </div>
    {downloadError && <p role="alert">{downloadError}</p>}
    {document.currentVersion && document.replaceable && <form className="flex flex-wrap items-end gap-2" onSubmit={event => {
      event.preventDefault()
      const file = new FormData(event.currentTarget).get('replacement')
      if (!(file instanceof File) || !file.size) return
      if (!window.confirm('Upload a new version of this document?')) return
      setProgress(0)
      replace.mutate(file)
    }}>
      <label>Choose a replacement<input name="replacement" type="file" accept=".pdf,.jpg,.jpeg,.png,.doc,.docx,.txt" required className="block max-w-full rounded border p-1" /></label>
      <Button type="submit" size="sm" variant="outline" disabled={replace.isPending}>Replace</Button>
      {replace.isPending && <progress aria-label="Replacement upload progress" max={100} value={progress} />}
      {replace.isError && <p role="alert">{getErrorMessage(replace.error)}</p>}
    </form>}
  </article>
}

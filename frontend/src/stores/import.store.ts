import { defineStore } from 'pinia'

import * as importApi from '@/api/import.api'
import type { UUID } from '@/types/api'
import type { ImportJobResponse } from '@/types/import'

const LAST_IMPORT_JOB_ID_KEY = 'interreview:last-import-job-id'

interface ImportState {
  title: string
  markdown: string
  currentJob: ImportJobResponse | null
  polling: boolean
  submitting: boolean
  pollTimer: number | null
}

export const useImportStore = defineStore('import', {
  state: (): ImportState => ({
    title: '',
    markdown: '',
    currentJob: null,
    polling: false,
    submitting: false,
    pollTimer: null,
  }),
  getters: {
    isFinished: (state) => state.currentJob?.status === 'COMPLETED' || state.currentJob?.status === 'FAILED',
  },
  actions: {
    async importText() {
      this.submitting = true
      try {
        const response = await importApi.importText({
          title: this.title,
          markdown: this.markdown,
        })
        window.localStorage.setItem(LAST_IMPORT_JOB_ID_KEY, response.jobId)
        await this.loadJob(response.jobId)
        this.startPolling(response.jobId)
        return response
      } finally {
        this.submitting = false
      }
    },
    async loadJob(jobId: UUID) {
      this.currentJob = await importApi.getImportJob(jobId)
      window.localStorage.setItem(LAST_IMPORT_JOB_ID_KEY, jobId)
      return this.currentJob
    },
    async restoreCurrentJob() {
      if (this.currentJob) {
        if (!isFinishedJob(this.currentJob)) {
          this.startPolling(this.currentJob.jobId)
        }
        return this.currentJob
      }
      const jobId = window.localStorage.getItem(LAST_IMPORT_JOB_ID_KEY)
      let restoredJob: ImportJobResponse | null = null

      if (jobId) {
        try {
          restoredJob = await this.loadJob(jobId)
        } catch {
          restoredJob = null
        }
      }

      if (!restoredJob) {
        try {
          restoredJob = await importApi.getLatestImportJob()
          this.currentJob = restoredJob
          if (restoredJob) {
            window.localStorage.setItem(LAST_IMPORT_JOB_ID_KEY, restoredJob.jobId)
          } else {
            window.localStorage.removeItem(LAST_IMPORT_JOB_ID_KEY)
          }
        } catch {
          this.currentJob = null
          this.stopPolling()
          return null
        }
      }

      if (!restoredJob) {
        this.stopPolling()
        return null
      }

      if (!isFinishedJob(restoredJob)) {
        this.startPolling(restoredJob.jobId)
      }
      return restoredJob
    },
    startPolling(jobId: UUID) {
      this.stopPolling()
      this.polling = true
      this.pollTimer = window.setInterval(async () => {
        try {
          const job = await this.loadJob(jobId)
          if (job.status === 'COMPLETED' || job.status === 'FAILED') {
            this.stopPolling()
          }
        } catch {
          this.stopPolling()
        }
      }, 1500)
    },
    stopPolling() {
      if (this.pollTimer !== null) {
        window.clearInterval(this.pollTimer)
      }
      this.pollTimer = null
      this.polling = false
    },
    resetDraft() {
      this.title = ''
      this.markdown = ''
      this.currentJob = null
      window.localStorage.removeItem(LAST_IMPORT_JOB_ID_KEY)
      this.stopPolling()
    },
  },
})

function isFinishedJob(job: ImportJobResponse) {
  return job.status === 'COMPLETED' || job.status === 'FAILED'
}

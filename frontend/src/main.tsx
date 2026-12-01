import React, { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App'
import { AppErrorBoundary } from './components/common/AppErrorBoundary'

function NumericInputBehavior() {
  React.useEffect(() => {
    const selectNumberValue = (event: FocusEvent) => {
      const input = event.target
      if (input instanceof HTMLInputElement && input.type === 'number' && !input.disabled && !input.readOnly) input.select()
    }
    const preventWheelMutation = (event: WheelEvent) => {
      const input = event.target
      if (input instanceof HTMLInputElement && input.type === 'number' && document.activeElement === input) input.blur()
    }
    document.addEventListener('focusin', selectNumberValue)
    document.addEventListener('wheel', preventWheelMutation, { passive: true })
    return () => {
      document.removeEventListener('focusin', selectNumberValue)
      document.removeEventListener('wheel', preventWheelMutation)
    }
  }, [])
  return null
}

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <AppErrorBoundary><NumericInputBehavior /><App /></AppErrorBoundary>
  </StrictMode>,
)

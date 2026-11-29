import { useEffect, useId, useRef, useState } from "react"
import type { ReactNode } from "react"

export function AdminManagementEditor({ selectedId, heading, children }: {
  selectedId: string | number | null, heading: string, children: ReactNode,
}) {
  const [open, setOpen] = useState(selectedId != null)
  const panel = useRef<HTMLDivElement>(null)
  const id = useId()
  useEffect(() => {
    if (selectedId == null || !window.matchMedia("(max-width: 1359px)").matches) return
    setOpen(true)
    requestAnimationFrame(() => panel.current?.focus())
  }, [selectedId])
  return <div className="admin-editor">
    <button type="button" className="admin-editor-toggle" aria-expanded={open} aria-controls={id}
      onClick={() => setOpen(value => !value)}>{open ? "편집 양식 접기" : heading}</button>
    <div id={id} className={`admin-editor-content ${open ? "is-expanded" : ""}`} tabIndex={-1} ref={panel}>
      {children}
    </div>
  </div>
}

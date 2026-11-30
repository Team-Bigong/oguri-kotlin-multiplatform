import React from "react"
import { createRoot } from "react-dom/client"
import { AdminApp } from "./AdminApp"
import "../../styles.css"

export function mountAdmin(): void {
  document.title = "오구리 어드민"
  const root = document.createElement("div")
  root.id = "root"
  document.body.append(root)

  createRoot(root).render(
    <React.StrictMode>
      <AdminApp />
    </React.StrictMode>
  )
}

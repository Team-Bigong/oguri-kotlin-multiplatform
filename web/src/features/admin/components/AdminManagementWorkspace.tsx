import { useId, useRef, useState } from "react"
import type { ReactNode } from "react"
import { ActionButton } from "./ActionButton"
import { AdminIcon } from "./AdminIcon"

type RecordId = string | number
type RecordItem = { id: RecordId }

type Props<Item extends RecordItem> = {
  entity: string
  searchLabel: string
  search: string
  onSearch: (value: string) => void
  items: Item[]
  totalCount: number
  selectedItem: Item | undefined
  title: (item: Item) => string
  detail: (item: Item) => string
  onSelect: (item: Item) => Promise<void> | void
  onReset: () => Promise<void> | void
  onDelete: (id: Item["id"]) => Promise<void> | void
  locked?: boolean
  children: ReactNode
}

export function AdminManagementWorkspace<Item extends RecordItem>({
  entity, searchLabel, search, onSearch, items, totalCount, selectedItem, title, detail, onSelect, onReset, onDelete, locked = false, children,
}: Props<Item>) {
  const [open, setOpen] = useState(selectedItem != null)
  const [operation, setOperation] = useState<"switching" | "deleting">()
  const busy = operation != null
  const listTitle = useId()
  const editorTitle = useId()
  const editor = useRef<HTMLElement>(null)
  const opener = useRef<HTMLButtonElement | null>(null)
  const confirmation = useRef<HTMLDialogElement>(null)
  const confirmHeading = useId()
  const confirmTarget = useId()

  const openEditor = async (button: HTMLButtonElement, load?: () => Promise<void> | void) => {
    if (busy || locked) return
    opener.current = button
    if (load) {
      setOperation("switching")
      try {
        await load()
      } finally {
        setOperation(undefined)
      }
    }
    setOpen(true)
    requestAnimationFrame(() => editor.current?.focus())
  }
  const closeEditor = () => {
    setOpen(false)
    opener.current?.focus()
  }

  return <div className="admin-manage-grid">
    <section className="admin-panel admin-records" aria-labelledby={listTitle}>
      <header><h2 id={listTitle}>{entity} 목록</h2>
        <button type="button" className="admin-primary" disabled={busy || locked}
          onClick={event => void openEditor(event.currentTarget, selectedItem ? onReset : undefined)}>새 {entity}</button>
      </header>
      <input type="search" aria-label={searchLabel} placeholder={searchLabel} value={search}
        onChange={event => onSearch(event.target.value)} />
      <p className="admin-record-count" role="status">{search.trim()
        ? `검색 결과 ${items.length.toLocaleString("ko-KR")}건 · 전체 ${totalCount.toLocaleString("ko-KR")}건`
        : `전체 ${totalCount.toLocaleString("ko-KR")}건`}</p>
      {items.length ? <ul>
        {items.map(item => <li key={item.id}>
          <button type="button" aria-current={item.id === selectedItem?.id ? "true" : undefined} disabled={busy || locked}
            onClick={event => void openEditor(event.currentTarget, item.id === selectedItem?.id ? undefined : () => onSelect(item))}>
            <span><span data-record-title>{title(item)}</span><small>{detail(item)}</small></span>
            <AdminIcon name="next" size={15} />
          </button>
        </li>)}
      </ul> : <div className="admin-empty"><p>{search.trim() ? "검색 결과가 없어요. 다른 검색어를 입력해 보세요." : "아직 등록된 항목이 없어요."}</p></div>}
    </section>
    <section className="admin-panel admin-editor" ref={editor} data-open={open} tabIndex={-1}
      aria-labelledby={editorTitle} aria-busy={busy}>
      <header>
        <h2 id={editorTitle}>{selectedItem ? entity + " 편집" : "새 " + entity}</h2>
        <div className="admin-actions">
          {selectedItem && <button type="button" className="admin-action-button" data-variant="danger" disabled={busy || locked}
            onClick={() => confirmation.current?.showModal()}>삭제</button>}
          <button className="admin-mobile-editor-close" type="button" onClick={closeEditor}>목록으로</button>
        </div>
      </header>
      {busy ? <div role="status" className="admin-empty"><p>{operation === "deleting" ? "항목을 삭제하는 중" : "선택한 항목을 불러오는 중"}</p></div> : children}
    </section>
    <dialog className="admin-form-dialog" ref={confirmation} aria-labelledby={confirmHeading} aria-describedby={confirmTarget}>
      <h2 id={confirmHeading}>{entity} 삭제</h2>
      {selectedItem && <p id={confirmTarget}>
        <strong>{title(selectedItem)}</strong><br />
        <span className="admin-small">{detail(selectedItem)}</span>
      </p>}
      <div className="admin-actions">
        <button type="button" autoFocus onClick={() => confirmation.current?.close()}>취소</button>
        <ActionButton label="삭제하기" variant="danger" onPress={() => {
          confirmation.current?.close()
          if (!selectedItem || busy || locked) return
          setOperation("deleting")
          void Promise.resolve(onDelete(selectedItem.id)).finally(() => setOperation(undefined))
        }} />
      </div>
    </dialog>
  </div>
}

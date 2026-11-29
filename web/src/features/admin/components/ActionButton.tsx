import type { JSX } from "react"

export type ActionButtonVariant = "primary" | "secondary" | "danger"

type ActionButtonProps = {
  label: string
  onPress: () => void
  variant?: ActionButtonVariant
}

export function ActionButton({ label, onPress, variant = "primary" }: ActionButtonProps): JSX.Element {
  return <button type="button" className="admin-action-button" data-variant={variant} onClick={onPress}>{label}</button>
}

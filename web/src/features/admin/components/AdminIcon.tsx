const icons = {
  overview: "M3 3h7v7H3z M14 3h7v7h-7z M3 14h7v7H3z M14 14h7v7h-7z",
  users: "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2 M12 7a3 3 0 1 1-6 0 3 3 0 0 1 6 0 M22 21v-2a4 4 0 0 0-3-3.9 M16 4.1a3 3 0 0 1 0 5.8",
  acquisition: "M21 3l-9 9 M15 3h6v6 M12 5H5a2 2 0 0 0-2 2v12a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2v-7",
  recommendations: "M12 2l2.7 6.8L22 12l-7.3 3.2L12 22l-2.7-6.8L2 12l7.3-3.2z",
  travel: "M3 9l6-3 6 3 6-3v13l-6 3-6-3-6 3z M9 6v13 M15 9v13",
  events: "M3 18h18 M5 14l5-6 4 3 5-7 M17 4h2v2",
  explore: "M3 4h18l-7 8v6l-4 2v-8z",
  reports: "M7 3h7l4 4v14H6V3h1 M14 3v5h4 M9 12h6 M9 16h6",
  collection: "M2 12h5l3-7 4 14 3-7h5",
  destinations: "M20 10c0 5.5-8 11-8 11s-8-5.5-8-11a8 8 0 0 1 16 0z M15 10a3 3 0 1 1-6 0 3 3 0 0 1 6 0",
  countries: "M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0z M3 12h18 M12 3c2 2.5 3 5.5 3 9s-1 6.5-3 9c-2-2.5-3-5.5-3-9s1-6.5 3-9z",
  members: "M3 5h18v14H3z M8 11a2 2 0 1 0 0-4 2 2 0 0 0 0 4z M5 16a3 3 0 0 1 6 0 M14 9h4 M14 14h4",
  holidays: "M4 6h16v15H4z M8 3v6 M16 3v6 M4 11h16 M8 15h2 M14 15h2",
  refresh: "M20 8a8 8 0 1 0 .3 7 M20 3v5h-5",
  logout: "M11 4H4v16h7 M10 12h11 M17 8l4 4-4 4",
  menu: "M4 6h16 M4 12h16 M4 18h16",
  close: "M6 6l12 12 M18 6 6 18",
  arrow: "M4 12h15 M14 7l5 5-5 5",
  previous: "M15 6l-6 6 6 6",
  next: "M9 6l6 6-6 6",
  table: "M3 5h18v14H3z M3 10h18 M3 14h18 M10 10v9",
  flag: "M5 21V4 M5 5c4-4 8 4 14 0v10c-6 4-10-4-14 0",
} as const

export type AdminIconName = keyof typeof icons

export function AdminIcon({ name, size = 18 }: { name: AdminIconName, size?: number }) {
  return <svg aria-hidden="true" focusable="false" width={size} height={size} viewBox="0 0 24 24"
    fill="none" stroke="currentColor" strokeWidth="1.65" strokeLinecap="round" strokeLinejoin="round">
    <path d={icons[name]} />
  </svg>
}

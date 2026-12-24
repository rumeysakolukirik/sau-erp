// Basit çizgi ikonlar (24×24, stroke). Dış kütüphane yok; her ikon birkaç SVG yolundan ibaret.
const PATHS = {
  home: ['M3 10.5 12 3l9 7.5', 'M5 9.5V21h14V9.5', 'M10 21v-6h4v6'],
  invoice: ['M6 2h9l5 5v15H6z', 'M14 2v6h6', 'M9 13h7', 'M9 17h7'],
  truck: ['M1 4h14v12H1z', 'M15 9h4l3 3v4h-7', 'M5.5 19a1.5 1.5 0 1 0 0-.01', 'M18.5 19a1.5 1.5 0 1 0 0-.01'],
  inbox: ['M3 13h5l1.5 3h5L16 13h5', 'M5.5 4h13L21 13v7H3v-7z'],
  users: ['M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z', 'M1 21v-1a6 6 0 0 1 12 0v1', 'M16 3.5a4 4 0 0 1 0 7', 'M19 21v-1a6 6 0 0 0-3-5.2'],
  clock: ['M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z', 'M12 7v5l3 2'],
  box: ['M21 8 12 3 3 8v8l9 5 9-5z', 'M3 8l9 5 9-5', 'M12 13v8'],
  chart: ['M4 20V10', 'M10 20V4', 'M16 20v-7', 'M22 20H2'],
  repeat: ['M17 2l4 4-4 4', 'M3 11V9a3 3 0 0 1 3-3h15', 'M7 22l-4-4 4-4', 'M21 13v2a3 3 0 0 1-3 3H3'],
  warehouse: ['M2 21V8l10-5 10 5v13', 'M6 21v-9h12v9', 'M6 16h12'],
  wallet: ['M3 7h16a2 2 0 0 1 2 2v10H3z', 'M3 7V5a2 2 0 0 1 2-2h11v4', 'M16 13h2'],
  bank: ['M3 10h18', 'M12 3l9 5H3z', 'M5 10v8', 'M9.5 10v8', 'M14.5 10v8', 'M19 10v8', 'M3 21h18'],
  cheque: ['M2 6h20v12H2z', 'M6 10h6', 'M6 14h4', 'M15 14h3'],
  report: ['M12 3v9h9', 'M21 12a9 9 0 1 1-9-9'],
  upload: ['M12 15V3', 'M7 8l5-5 5 5', 'M4 15v6h16v-6'],
  settings: ['M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z', 'M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-2.9 1.2V21a2 2 0 0 1-4 0v-.1a1.7 1.7 0 0 0-2.9-1.2l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1A1.7 1.7 0 0 0 3 15.5H3a2 2 0 0 1 0-4h.1A1.7 1.7 0 0 0 4.6 9a1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 0 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 0 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z'],
  logout: ['M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4', 'M16 17l5-5-5-5', 'M21 12H9'],
  alert: ['M12 9v4', 'M12 17h.01', 'M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z'],
  calendar: ['M4 5h16v16H4z', 'M4 10h16', 'M8 2v5', 'M16 2v5', 'M9 15l2 2 4-4'],
  check: ['M20 6 9 17l-5-5'],
  trend: ['M3 17l6-6 4 4 8-8', 'M14 7h7v7'],
  coins: ['M8 8a6 3 0 1 0 0 .01', 'M2 8v4c0 1.7 2.7 3 6 3s6-1.3 6-3V8', 'M10 15.8V18c0 1.7 2.7 3 6 3s6-1.3 6-3v-6c0-1.6-2.4-2.9-5.5-3'],
  mail: ['M3 5h18v14H3z', 'M3 6l9 7 9-7'],
  bell: ['M18 9a6 6 0 0 0-12 0c0 7-3 8-3 8h18s-3-1-3-8', 'M10 21h4'],
  sliders: ['M4 6h10', 'M18 6h2', 'M4 12h2', 'M10 12h10', 'M4 18h8', 'M16 18h4', 'M16 8a2 2 0 1 0 0-.01', 'M8 14a2 2 0 1 0 0-.01', 'M14 20a2 2 0 1 0 0-.01'],
  radar: ['M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18z', 'M12 16a4 4 0 1 0 0-8', 'M12 12l6-6', 'M12 12h.01'],
  chevron: ['M9 18l6-6-6-6'],
};

export default function Icon({ name, size = 18, className = '' }) {
  const d = PATHS[name] ?? PATHS.box;
  return (
    <svg className={`icon ${className}`} width={size} height={size} viewBox="0 0 24 24" fill="none" stroke="currentColor"
      strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
      {d.map((p) => <path key={p} d={p} />)}
    </svg>
  );
}

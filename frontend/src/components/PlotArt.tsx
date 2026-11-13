/**
 * A drawn landscape used when a listing has no photo yet: sky, fields and a marked plot,
 * coloured from the listing id so every card looks different but stays stable.
 */
const PALETTES = [
  { sky: ['#cfe8ff', '#f4f9ff'], hills: '#9fcf9a', field: '#c9e4a7', field2: '#b5d98c', plot: '#f4a417' },
  { sky: ['#ffe2c2', '#fff6ea'], hills: '#d9b77e', field: '#e9d29b', field2: '#dcc07c', plot: '#0e7c4f' },
  { sky: ['#d9f2ec', '#f3fbf8'], hills: '#7fbf9a', field: '#a8d7b4', field2: '#93cba1', plot: '#c4320a' },
  { sky: ['#e6e0ff', '#f7f5ff'], hills: '#a6b98d', field: '#cfdcae', field2: '#bfd096', plot: '#0e7c4f' },
  { sky: ['#fde7e2', '#fff7f4'], hills: '#b8c68a', field: '#dfe3b0', field2: '#cdd496', plot: '#1d4ab8' },
];

function hash(seed: string): number {
  let h = 2166136261;
  for (let i = 0; i < seed.length; i++) {
    h ^= seed.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  return Math.abs(h);
}

export function PlotArt({ seed, kind, label }: { seed: string; kind?: string; label?: string }) {
  const h = hash(seed);
  const p = PALETTES[h % PALETTES.length]!;
  const shift = (h >> 3) % 60;
  const id = `g${h % 100000}`;
  return (
    <svg viewBox="0 0 400 250" preserveAspectRatio="xMidYMid slice" role="img" aria-label={label ?? 'Plot illustration'}>
      <defs>
        <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor={p.sky[0]} />
          <stop offset="1" stopColor={p.sky[1]} />
        </linearGradient>
      </defs>
      <rect width="400" height="250" fill={`url(#${id})`} />
      <circle cx={300 - shift} cy="58" r="22" fill="#ffd46b" opacity="0.85" />
      <path d={`M0 140 Q ${80 + shift} 95 170 128 T 400 118 V250 H0Z`} fill={p.hills} />
      <path d="M0 165 L400 150 V250 H0Z" fill={p.field} />
      <path d="M0 200 L400 182 V250 H0Z" fill={p.field2} />
      {kind === 'AGRICULTURAL' ? (
        <g stroke={p.field2} strokeWidth="3" opacity="0.9">
          {[0, 1, 2, 3, 4, 5].map((i) => <path key={i} d={`M${20 + i * 64} 250 L${150 + i * 40} 160`} />)}
        </g>
      ) : (
        <g fill="#ffffff" opacity="0.75">
          <rect x={40 + (shift % 20)} y="120" width="26" height="22" />
          <path d={`M${37 + (shift % 20)} 122 l16 -14 l16 14z`} />
          <rect x="330" y="112" width="22" height="20" />
          <path d="M327 114 l14 -12 l14 12z" />
        </g>
      )}
      <polygon points="150,170 270,162 300,215 120,226" fill={p.plot} fillOpacity="0.16" stroke={p.plot} strokeWidth="2.5"
        strokeDasharray="7 5" />
      {[[150, 170], [270, 162], [300, 215], [120, 226]].map(([x, y]) => (
        <circle key={`${x}-${y}`} cx={x} cy={y} r="4" fill={p.plot} />
      ))}
      <path d="M0 240 Q 200 228 400 236" stroke="#ffffff" strokeOpacity="0.5" strokeWidth="6" fill="none" />
    </svg>
  );
}

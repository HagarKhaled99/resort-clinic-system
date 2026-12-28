// Picture of the login page: sun (or moon) setting into the sea, sailboat, clinic on the beach, umbrella and palms.
// Pure SVG, no image files. Day and night are the same drawing in other colours; clouds only by day, stars only by night.
//
// The whole drawing is always visible: it stands at the bottom of the panel and the sky above it is the panel's
// own background (Login.css). Sea and sand are drawn much wider than the picture, so a wide panel has no empty sides.

const HORIZON = 630;

const DAY = {
  sea: '#3b82c0', mountains: '#86b0ce', disc: '#f6bd4f', halo: '#f4ebd3', haloOuter: '#d3e7f5', glint: '#f6bd4f',
  sand: '#ecd9ae', palm: '#1d5a50',
};
const NIGHT = {
  sea: '#1f3767', mountains: '#212f5b', disc: '#efe6c8', halo: '#2a3866', haloOuter: '#1d2a54', glint: '#efe6c8',
  sand: '#8d8674', palm: '#0b142c',
};

const STARS = [[646, 85, 4], [929, 77, 4], [545, 133, 3], [803, 142, 5], [1010, 209, 5], [875, 238, 3], [1034, 373, 4], [354, 541, 3]];
const REFLECTION = [[675, 887, 650], [700, 862, 674], [686, 876, 699], [722, 840, 723], [709, 853, 748]];

/** One palm: (x, y) is where the leaves meet, the trunk runs down to (footX, below the picture). */
function Palm({ x, y, footX, size = 1, color }) {
  const foot = 1040;
  return (
    <g fill={color}>
      <path d={`M${x - 6} ${y} Q ${x - 4} ${(y + foot) / 2} ${footX - 11} ${foot} H ${footX + 11} Q ${x + 10} ${(y + foot) / 2} ${x + 7} ${y} Z`} />
      <g transform={`translate(${x} ${y}) scale(${size})`}>
        <path d="M0 6 Q -10 -80 -92 -112 Q -48 -52 0 6 Z" />
        <path d="M0 6 Q 10 -88 102 -122 Q 50 -56 0 6 Z" />
        <path d="M0 6 Q 60 -92 155 -25 Q 74 -46 0 6 Z" />
        <path d="M0 6 Q -60 -92 -152 -25 Q -74 -46 0 6 Z" />
        <path d="M0 6 Q 108 -40 134 60 Q 84 -6 0 6 Z" />
        <path d="M0 6 Q -108 -40 -132 72 Q -84 -6 0 6 Z" />
      </g>
    </g>
  );
}

const Cloud = ({ x, y, size = 1 }) => (
  <path transform={`translate(${x} ${y}) scale(${size})`} fill="#ffffff"
        d="M20 75 A20 20 0 0 1 22 34 A38 38 0 0 1 92 20 A30 30 0 0 1 137 36 A20 20 0 0 1 138 75 Z" />
);

export default function LoginScene({ night = false }) {
  const c = night ? NIGHT : DAY;
  return (
    <svg className="login-scene" viewBox="18 6 1068 1024" preserveAspectRatio="xMidYMax meet"
         aria-hidden="true" data-scene={night ? 'night' : 'day'}>
      {night && <g fill="#ffffff">{STARS.map(([x, y, r]) => <circle key={x} cx={x} cy={y} r={r} />)}</g>}

      {/* sun or moon with its glow; the sea covers the lower half */}
      <circle cx="781" cy="634" r="197" fill={c.haloOuter} />
      <circle cx="781" cy="634" r="155" fill={c.halo} />
      <circle cx="781" cy="634" r="112" fill={c.disc} />
      {night && (
        <g fill="#d9cfae">
          <circle cx="742" cy="573" r="15" />
          <circle cx="815" cy="555" r="9" />
          <circle cx="831" cy="604" r="18" />
          <circle cx="777" cy="612" r="8" />
        </g>
      )}
      <path d={`M22 ${HORIZON} Q 180 530 354 589 Q 480 515 640 ${HORIZON} Z`} fill={c.mountains} />
      {!night && <><Cloud x={855} y={288} /><Cloud x={531} y={488} size={0.67} /></>}

      <rect x="-3000" y={HORIZON} width="7000" height="500" fill={c.sea} />
      <g stroke={c.glint} strokeWidth="8" strokeLinecap="round">
        {REFLECTION.map(([from, to, y]) => <path key={y} d={`M${from} ${y} H${to}`} />)}
      </g>

      {/* sailboat */}
      <path d="M432 598 V661 H395 Z" fill="#efbf6a" />
      <path d="M438 586 V661 H475 Z" fill="#ffffff" />
      <path d="M387 667 H485 L473 685 H399 Z" fill="#f4f1ea" />

      {/* beach with a line of foam */}
      <path d="M-3000 861 H18 Q 130 838 300 852 T 620 850 Q 780 830 900 840 T 1086 836 H4000 V1100 H-3000 Z"
            fill={c.sand} stroke="#ffffff" strokeWidth="12" />

      {/* clinic */}
      <rect x="416" y="734" width="135" height="52" fill="#ffffff" />
      <rect x="408" y="728" width="150" height="8" fill="#e8774a" />
      <rect x="381" y="794" width="204" height="117" fill="#f4f1ea" />
      <rect x="372" y="783" width="224" height="14" fill="#e8774a" />
      <rect x="467" y="742" width="33" height="33" rx="6" fill="#c64a3d" />
      <path d="M480 748 h7 v7 h7 v7 h-7 v7 h-7 v-7 h-7 v-7 h7 Z" fill="#ffffff" />
      <g fill="#efbf6a">
        {[396, 432, 506, 542].map((x) => <rect key={x} x={x} y="814" width="29" height="31" />)}
      </g>
      <path d="M468 911 V843 a15 14 0 0 1 30 0 V911 Z" fill="#203969" />

      {/* umbrella and sunbed */}
      <rect x="764" y="880" width="7" height="83" fill="#755335" />
      <path d="M699 884 Q 712 833 767 833 Q 822 833 836 884 Z" fill="#5b8fd6" />
      <path d="M745 884 Q 747 840 767 833 Q 787 840 790 884 Z" fill="#ffffff" />
      <path d="M817 967 H885 L909 937 L918 944 L894 978 H817 Z" fill="#ffffff" />

      <Palm x={28} y={793} footX={47} size={0.76} color={c.palm} />
      <Palm x={172} y={696} footX={144} color={c.palm} />
      <Palm x={1042} y={764} footX={1062} size={0.92} color={c.palm} />
    </svg>
  );
}

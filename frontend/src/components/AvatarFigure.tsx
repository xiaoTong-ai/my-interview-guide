import { useEffect, useId, useRef, type RefObject } from 'react';
import type { AvatarState } from '../types/avatar';

/** Project-native illustration. This local mode is explicitly distinct from rendered human video. */
export default function AvatarFigure({ character, speaking, state = 'IDLE', analyser, onReady, onFailure }: {
  character: string; speaking: boolean; state?: AvatarState; analyser: RefObject<AnalyserNode | null>;
  onReady: () => void; onFailure: () => void;
}) {
  const mouth = useRef<SVGEllipseElement>(null), head = useRef<SVGGElement>(null);
  const body = useRef<SVGGElement>(null), eyes = useRef<SVGGElement>(null), gaze = useRef<SVGGElement>(null);
  const id = useId().replace(/:/g, '');
  const male = character === 'atlas';
  useEffect(() => { onReady(); }, [onReady]);
  useEffect(() => {
    let frame = 0, previous = 0, slow = 0, smoothed = 0;
    const reduced = window.matchMedia('(prefers-reduced-motion: reduce)');
    const data = new Uint8Array(256);
    const draw = (now: number) => {
      try {
        if (previous && now - previous > 150) slow++; else slow = Math.max(0, slow - 1);
        previous = now;
        if (slow >= 15) { onFailure(); return; }
        let volume = 0;
        if (speaking && analyser.current) {
          analyser.current.getByteTimeDomainData(data);
          volume = Math.sqrt(data.reduce((sum, n) => sum + ((n - 128) / 128) ** 2, 0) / data.length);
        }
        smoothed = !speaking || volume < 0.002 ? 0 : smoothed + (volume - smoothed) * (volume > smoothed ? 0.55 : 0.3);
        mouth.current?.setAttribute('ry', String(reduced.matches ? 2 : 2 + Math.min(10, smoothed * 58)));
        const still = reduced.matches || state === 'PAUSED' || state === 'ENDED';
        const listening = state === 'LISTENING';
        const angle = still ? 0 : state === 'THINKING' ? -3 : listening ? Math.sin(now / 1050) * 1.1 : Math.sin(now / 2100) * 0.65;
        head.current?.setAttribute('transform', `translate(0 ${still ? 0 : Math.sin(now / 1600) * 1.1}) rotate(${angle} 210 260)`);
        body.current?.setAttribute('transform', `translate(0 ${still ? 0 : Math.sin(now / 1800) * 0.8})`);
        const blinkPhase = (now % 4300) / 4300;
        const blink = !still && blinkPhase > 0.965 ? Math.max(0.08, Math.abs(blinkPhase - 0.9825) / 0.0175) : 1;
        eyes.current?.setAttribute('transform', `translate(0 ${184 * (1 - blink)}) scale(1 ${blink})`);
        gaze.current?.setAttribute('transform', state === 'THINKING' ? 'translate(-1.8 -1.2)' : 'translate(0 0)');
        frame = requestAnimationFrame(draw);
      } catch (error) { console.warn('数字人动画已降级', error); onFailure(); }
    };
    frame = requestAnimationFrame(draw);
    return () => { cancelAnimationFrame(frame); mouth.current?.setAttribute('ry', '2'); };
  }, [speaking, state, analyser, onFailure]);
  return <svg role="img" aria-label={male ? '远山数字人' : '星澜数字人'} data-testid="avatar-figure"
    data-expression={state.toLowerCase()} viewBox="0 0 420 480" className="h-full w-full max-w-[420px] drop-shadow-2xl">
    <defs>
      <linearGradient id={`${id}-skin`} x1="0" y1="0" x2="1" y2="1"><stop stopColor="#ffe3cf"/><stop offset=".55" stopColor="#eebc9c"/><stop offset="1" stopColor="#ce9379"/></linearGradient>
      <linearGradient id={`${id}-jacket`} x1="0" y1="0" x2="1" y2="1"><stop stopColor={male ? '#2f4b54' : '#ebe4dd'}/><stop offset="1" stopColor={male ? '#102b36' : '#b5aba4'}/></linearGradient>
      <linearGradient id={`${id}-hair`} x1="0" y1="0" x2="1" y2="1"><stop stopColor={male ? '#33414a' : '#4e3635'}/><stop offset=".6" stopColor={male ? '#16232b' : '#281b20'}/><stop offset="1" stopColor="#111820"/></linearGradient>
      <radialGradient id={`${id}-cheek`}><stop stopColor="#ca7b70" stopOpacity=".32"/><stop offset="1" stopColor="#ca7b70" stopOpacity="0"/></radialGradient>
    </defs>
    {!male && <path d="M133 169Q106 62 204 62Q306 57 292 208L319 350Q249 384 111 342Z" fill={`url(#${id}-hair)`}/>}
    <g ref={body}>
      <path d="M49 479L63 365Q77 321 156 303L264 303Q342 321 358 365L373 479Z" fill={`url(#${id}-jacket)`}/>
      <path d="M171 280L170 316L210 350L250 316L249 280" fill={`url(#${id}-skin)`}/>
      <path d="M171 305L210 336L249 305L265 343L239 479L184 479L155 341Z" fill={male ? '#f0eee9' : '#fcf7ef'}/>
      <path d="M154 307L187 338L171 365L195 383L173 479L119 336Z M266 307L233 338L249 365L225 383L247 479L301 336Z" fill={male ? '#375762' : '#f4ece3'} stroke={male ? '#59737b' : '#a99b91'} strokeWidth="1"/>
      <path d="M89 365L109 479M331 365L311 479" stroke={male ? '#0c222d' : '#978b84'} strokeWidth="2" opacity=".55"/>
      <path d="M192 337L210 354L228 337L223 368L210 383L197 368Z" fill={male ? '#284552' : '#c4a08d'} opacity={male ? 1 : 0}/>
      <path d="M210 383L197 470L210 480L223 470Z" fill="#284552" opacity={male ? 1 : 0}/>
      <path d="M287 377L322 377" stroke={male ? '#a9b9b9' : '#8d7c72'} strokeWidth="2"/>
      <circle cx="149" cy="348" r="3" fill={male ? '#9cb9bd' : '#b88b54'}/>
    </g>
    <g ref={head}>
      <ellipse cx="150" cy="199" rx="11" ry="22" fill="#d69d83"/><ellipse cx="270" cy="199" rx="11" ry="22" fill="#d69d83"/>
      <path d="M152 151Q149 98 210 92Q271 99 268 151L264 224Q256 275 211 293Q165 276 157 226Z" fill={`url(#${id}-skin)`}/>
      <path d="M160 240Q180 281 212 285Q241 277 260 242" fill="none" stroke="#b97963" strokeOpacity=".32" strokeWidth="2"/>
      <ellipse cx="178" cy="219" rx="26" ry="20" fill={`url(#${id}-cheek)`}/><ellipse cx="245" cy="219" rx="26" ry="20" fill={`url(#${id}-cheek)`}/>
      <path d={male ? 'M147 174Q131 134 146 107Q160 76 211 74Q274 74 279 118L270 180L258 149L251 113Q215 144 164 137L157 174Z' : 'M145 181Q123 140 147 101Q177 59 230 78Q294 92 273 183L258 154L247 111Q207 156 159 154L155 184Z'} fill={`url(#${id}-hair)`}/>
      <path d={male ? 'M156 115Q197 105 240 92' : 'M148 124Q182 87 230 86M144 143Q187 115 215 93'} fill="none" stroke={male ? '#6b7680' : '#93685c'} strokeOpacity=".35" strokeWidth="2"/>
      <path d="M169 170Q181 163 194 169 M226 169Q239 163 251 170" stroke={male ? '#37414a' : '#65433b'} strokeWidth={male ? 4 : 2.7} fill="none" strokeLinecap="round"/>
      <g ref={eyes}>
        <path d="M168 184Q181 175 196 184Q183 193 168 184 M224 184Q238 175 252 184Q238 193 224 184" fill="#fff9f1"/>
        <g ref={gaze}><ellipse cx="183" cy="184" rx="4.7" ry="5.5" fill="#564136"/><ellipse cx="237" cy="184" rx="4.7" ry="5.5" fill="#564136"/><circle cx="184" cy="183" r="2.3" fill="#162532"/><circle cx="238" cy="183" r="2.3" fill="#162532"/><circle cx="185" cy="182" r="1.1" fill="white"/><circle cx="239" cy="182" r="1.1" fill="white"/></g>
        <path d="M168 184Q181 175 196 184 M224 184Q238 175 252 184" stroke="#624b42" strokeWidth="1.5" fill="none"/>
      </g>
      {male && <g fill="none" stroke="#53616a" strokeWidth="2"><rect x="163" y="173" width="39" height="25" rx="7"/><rect x="218" y="173" width="39" height="25" rx="7"/><path d="M202 181Q210 177 218 181M154 176L163 180M257 180L266 176"/></g>}
      <path d="M209 183L202 219Q208 224 217 219" stroke="#bd846d" strokeWidth="1.8" fill="none"/>
      <path d="M198 224Q209 229 221 224" stroke="#e2aa8b" strokeWidth="2" fill="none"/>
      <path d="M192 246Q210 238 229 246Q210 256 192 246" fill={male ? '#a76b60' : '#b66764'} opacity=".85"/>
      <ellipse ref={mouth} data-testid="avatar-mouth" cx="210" cy="246" rx="13" ry="2" fill="#683b3e"/>
      <path d="M199 265Q210 268 222 265" stroke="#c78c76" strokeWidth="1.5" fill="none" opacity=".5"/>
      {!male && <g fill="#c5a373"><circle cx="151" cy="222" r="3"/><circle cx="270" cy="222" r="3"/></g>}
    </g>
  </svg>;
}

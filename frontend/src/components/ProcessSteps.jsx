import { formatDateTime } from '../utils/format.js';

/** Sürecin adımları: biten, reddedilen ve şu an beklenen (AKS-03). Adımlar: {key, name, state, text, at}. */
export default function ProcessSteps({ title, steps }) {
  if (steps.length === 0) return null;
  return (
    <section className="card">
      <h2>{title}</h2>
      <ol className="steps">
        {steps.map((s, i) => (
          <li key={s.key} className={`step-${s.state}`} aria-current={s.state === 'waiting' ? 'step' : undefined}>
            <span className="check-icon">{{ done: '✓', rejected: '✗', waiting: i + 1 }[s.state]}</span>
            <div>
              <b>{s.name}</b>
              <div className="muted">{s.text}</div>
              {s.at && <small className="muted">{formatDateTime(s.at)}</small>}
            </div>
          </li>
        ))}
      </ol>
    </section>
  );
}

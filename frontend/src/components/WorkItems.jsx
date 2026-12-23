import { Link } from 'react-router-dom';
import { api } from '../api/client.js';
import { useApi } from '../hooks/useApi.js';
import { formatDate, formatMoney } from '../utils/format.js';
import { localIsoDate } from '../utils/returnDraft.js';
import DataState from './DataState.jsx';
import Icon from './Icon.jsx';

const ICONS = {
  INBOX: 'inbox', UNINVOICED_DESPATCH: 'truck', DRAFT_INVOICE: 'invoice', SEND_ERROR: 'alert', CHEQUE: 'cheque',
  OVERDUE: 'coins', REMINDER_DRAFT: 'mail', FAILED_EMAIL: 'mail', MAIL_FILE: 'inbox', MAILBOX_ERROR: 'mail', DRAFT_DESPATCH: 'truck', LOW_STOCK: 'box',
  EXPIRED_LOT: 'calendar', TRANSFER: 'truck', RADAR: 'radar', RADAR_MISSED: 'alert',
};
const VISIBLE = 8;

/** Bugün Masası (BGN-01): role göre iş listesi. Sıra sunucudan gelir: yasal süre, TL etkisi, bekleme süresi. */
export default function WorkItems() {
  const items = useApi(() => api.get('/work-items'));
  const today = localIsoDate();
  const list = items.data ?? [];
  return (
    <section className="card">
      <div className="page-head">
        <h2>Bugün Masası {list.length > 0 && <span className="muted">· {list.length} iş</span>}</h2>
        <small className="muted">Yasal süresi yaklaşan ve tutarı büyük olan üstte</small>
      </div>
      <DataState {...items}>
        {list.length === 0 && <p className="empty">Bugün sizi bekleyen iş yok.</p>}
        <ul className="work-items">
          {list.slice(0, VISIBLE).map((i) => (
            <li key={`${i.type}${i.title}${i.link}`}>
              <Link to={i.link}>
                <span className={`kpi-icon ${i.legalDeadline ? (i.legalDeadline <= today ? 'bad' : 'warn') : ''}`}>
                  <Icon name={ICONS[i.type]} size={18} />
                </span>
                <span className="work-text">
                  <b>{i.title}</b>
                  <small>{i.detail}</small>
                </span>
                <span className="work-side">
                  {i.amountTry !== undefined && i.amountTry !== null && <b>{formatMoney(i.amountTry)} ₺</b>}
                  {i.legalDeadline
                    ? <small className={i.legalDeadline <= today ? 'debt' : 'warn-text'}>{i.legalDeadline < today ? 'süresi geçti' : `son gün ${formatDate(i.legalDeadline)}`}</small>
                    : i.waitingDays > 0 && <small>{i.waitingDays} gündür</small>}
                </span>
              </Link>
            </li>
          ))}
        </ul>
        {list.length > VISIBLE && <p className="muted">ve {list.length - VISIBLE} iş daha</p>}
      </DataState>
    </section>
  );
}

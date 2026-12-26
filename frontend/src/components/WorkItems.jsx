import { useState } from 'react';
import { Link } from 'react-router-dom';
import { api } from '../api/client.js';
import { useApi } from '../hooks/useApi.js';
import { formatDate, formatMoney } from '../utils/format.js';
import { localIsoDate } from '../utils/returnDraft.js';
import DataState from './DataState.jsx';
import Icon from './Icon.jsx';

const ICONS = {
  INBOX: 'inbox', UNINVOICED_DESPATCH: 'truck', DRAFT_INVOICE: 'invoice', SEND_ERROR: 'alert', SEND_UNKNOWN: 'clock', SEND_SLOW: 'clock', INBOX_RESPONSE: 'alert', CHEQUE: 'cheque',
  OVERDUE: 'coins', REMINDER_DRAFT: 'mail', FAILED_EMAIL: 'mail', MAIL_FILE: 'inbox', MAILBOX_ERROR: 'mail', DRAFT_DESPATCH: 'truck', LOW_STOCK: 'box',
  EXPIRED_LOT: 'calendar', TRANSFER: 'truck', RADAR: 'radar', RADAR_MISSED: 'alert', EXCHANGE_DIFFERENCE: 'coins',
};
// Satırdaki tek işlem düğmesi: işin bitirileceği ekranı açar
const ACTIONS = {
  INBOX: 'Karar ver', UNINVOICED_DESPATCH: 'Faturayı kes', DRAFT_INVOICE: 'Onaya bak', SEND_ERROR: 'Yeniden gönder', SEND_UNKNOWN: 'Durumu gör', SEND_SLOW: 'Durumu gör', INBOX_RESPONSE: 'Yanıta bak', CHEQUE: 'Çeke git',
  OVERDUE: 'Cariye git', REMINDER_DRAFT: 'Taslaklara bak', FAILED_EMAIL: 'E-postalara bak', MAIL_FILE: 'Dosyalara bak', MAILBOX_ERROR: 'Hataya bak',
  DRAFT_DESPATCH: 'Onaya bak', LOW_STOCK: 'Ürüne git', EXPIRED_LOT: 'Partiye git', TRANSFER: 'Transferi aç', RADAR: 'Bulguyu aç', RADAR_MISSED: 'Radara git', EXCHANGE_DIFFERENCE: 'Karar ver',
};
const VISIBLE = 8;

function Due({ item, today }) {
  if (!item.dueDate) return <small>{item.waitingDays > 0 ? `${item.waitingDays} gündür bekliyor` : 'Son tarih yok'}</small>;
  const legal = Boolean(item.legalDeadline);
  const past = item.dueDate < today;
  return (
    <small className={past || (legal && item.dueDate === today) ? 'debt' : legal ? 'warn-text' : ''}>
      {past ? 'Süresi geçti:' : legal ? 'Yasal son gün' : 'Son tarih'} {formatDate(item.dueDate)}
    </small>
  );
}

/** Bugün Masası (BGN-01): role göre iş listesi. Sıra sunucudan gelir: yasal süre, TL etkisi, bekleme süresi. */
export default function WorkItems() {
  const items = useApi(() => api.get('/work-items'));
  const [all, setAll] = useState(false);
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
          {list.slice(0, all ? undefined : VISIBLE).map((i) => (
            <li key={`${i.type}${i.title}${i.link}`}>
              <div className="work-row">
                <span className={`kpi-icon ${i.legalDeadline ? (i.legalDeadline <= today ? 'bad' : 'warn') : ''}`}>
                  <Icon name={ICONS[i.type]} size={18} />
                </span>
                <span className="work-text">
                  <b>{i.title}</b>
                  <small>{i.detail}</small>
                </span>
                <span className="work-side">
                  {i.amountTry !== undefined && i.amountTry !== null && <b>{formatMoney(i.amountTry)} ₺</b>}
                  <Due item={i} today={today} />
                </span>
                <Link className="button" to={i.link} aria-label={`${ACTIONS[i.type]}: ${i.title}, ${i.detail}`}>{ACTIONS[i.type]}</Link>
              </div>
            </li>
          ))}
        </ul>
        {list.length > VISIBLE && (
          <button type="button" className="link-button" onClick={() => setAll(!all)}>
            {all ? 'Daha az göster' : `${list.length - VISIBLE} iş daha göster`}
          </button>
        )}
      </DataState>
    </section>
  );
}

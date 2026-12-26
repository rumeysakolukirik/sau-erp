import { Link } from 'react-router-dom';

/** Rakamın yanındaki "Neden bu rakam?" bağlantısı. what: ekran okuyucu için rakamın adı. */
export default function WhyLink({ to, what }) {
  return <Link className="why" to={to} title="Neden bu rakam?" aria-label={`Neden bu rakam? ${what}`}>Neden?</Link>;
}

/** Etiketli form alanı; backend'den gelen alan hatasını altında gösterir. */
export default function Field({ label, error, required, children, wide }) {
  return (
    <label className={`field${wide ? ' wide' : ''}`}>
      <span>
        {label}
        {required && <b className="req"> *</b>}
      </span>
      {children}
      {error && <small className="field-error">{error}</small>}
    </label>
  );
}

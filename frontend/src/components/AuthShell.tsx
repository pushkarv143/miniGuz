import type { ReactNode } from 'react';
import { Link } from 'react-router-dom';
import { Icon, Logo, type IconName } from './Icon';

const CUSTOMER_POINTS: { icon: IconName; text: string }[] = [
  { icon: 'shield', text: 'Every plot passes a 32-point legal and site check' },
  { icon: 'receipt', text: 'Reserve a plot with a small token, pay the rest safely' },
  { icon: 'building', text: 'Registry support and property care after you buy' },
];

const OFFICE_POINTS: { icon: IconName; text: string }[] = [
  { icon: 'plot', text: 'Register land, verify documents and publish listings' },
  { icon: 'phone', text: 'Work leads, book units for walk-in customers' },
  { icon: 'wallet', text: 'Record counter payments, approve refunds and commissions' },
];

/** Split sign-in layout: a branded panel on the left, the form on the right. */
export function AuthShell({ variant = 'customer', children }: { variant?: 'customer' | 'office'; children: ReactNode }) {
  const office = variant === 'office';
  const points = office ? OFFICE_POINTS : CUSTOMER_POINTS;
  return (
    <div className="auth-shell">
      <aside className={`auth-art ${office ? 'office' : ''}`}>
        <Link to="/" aria-label="MiniGaj home"><Logo light /></Link>
        <div>
          <h2>{office ? 'MiniGaj Office — run the whole sale from one desk.' : 'Land you can trust, from search to registry.'}</h2>
          <ul>
            {points.map((p) => <li key={p.text}><Icon name={p.icon} size={20} /> {p.text}</li>)}
          </ul>
        </div>
        <p style={{ opacity: 0.7, fontSize: '0.85rem', margin: 0 }}>
          {office ? 'For MiniGaj staff and registered agents only. Every action is audited.'
            : 'Trusted by buyers across Rajasthan, Haryana and Madhya Pradesh.'}
        </p>
      </aside>
      <div className="auth-panel">{children}</div>
    </div>
  );
}

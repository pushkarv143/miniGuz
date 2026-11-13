import { useEffect, useId, useMemo, useRef, useState, type ChangeEvent } from 'react';
import { ApiError } from '../api/client';
import { geoApi } from '../api/endpoints';
import type { PincodeDetails } from '../api/types';

/** The location part of an address or a plot. Every field but state is optional. */
export interface LocationValue {
  postalCode?: string;
  state: string;
  district?: string;
  city?: string;
  village?: string;
  tehsil?: string;
}

type PinStatus =
  | { kind: 'idle' }
  | { kind: 'checking' }
  | { kind: 'found'; details: PincodeDetails }
  | { kind: 'notFound' }
  | { kind: 'invalid' }
  | { kind: 'offline' };

const PIN = /^[1-9][0-9]{5}$/;
const OTHER = '__other__';

const same = (a?: string, b?: string) => !!a && !!b && a.trim().toLowerCase() === b.trim().toLowerCase();

/**
 * PIN-first Indian location fields. Typing a 6-digit PIN looks it up in the India Post
 * directory and fills state and district; city and village get the PIN's localities as
 * suggestions. State and district are picked from the official lists. Mismatches are
 * flagged as you type; the server refuses an unknown PIN or one outside the state.
 */
export function LocationFields({ value, onChange, showCity = true, villageLabel = 'Village / locality', required = true }: {
  value: LocationValue;
  onChange: (patch: Partial<LocationValue>) => void;
  showCity?: boolean;
  villageLabel?: string;
  /** State is required (an address or plot always needs one). */
  required?: boolean;
}) {
  const ids = useId();
  const [states, setStates] = useState<string[]>([]);
  // Which state the loaded list belongs to: right after a state change the old list must not count.
  const [districtList, setDistrictList] = useState<{ state: string; districts: string[] }>({ state: '', districts: [] });
  const [pin, setPin] = useState<PinStatus>({ kind: 'idle' });
  const [otherDistrict, setOtherDistrict] = useState(false);
  const typedPin = useRef(false); // fill state / district only after the user types a PIN, not for a saved address
  const lookup = useRef(0);

  useEffect(() => {
    geoApi.states().then(setStates).catch(() => setStates([]));
  }, []);

  // The saved state may be spelled differently ("RAJASTHAN", "Orissa"); show it as the listed name when it matches.
  const stateOption = states.find((s) => same(s, value.state));
  useEffect(() => {
    if (stateOption && stateOption !== value.state) onChange({ state: stateOption });
  }, [stateOption]); // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (!stateOption) return;
    geoApi.districts(stateOption)
      .then((list) => setDistrictList({ state: stateOption, districts: list }))
      .catch(() => setDistrictList({ state: stateOption, districts: [] }));
  }, [stateOption]);
  const districts = stateOption && districtList.state === stateOption ? districtList.districts : [];

  // A district the list does not have (e.g. a newly formed one) is kept and typed in.
  useEffect(() => {
    if (districts.length > 0 && value.district && !districts.some((d) => same(d, value.district))) setOtherDistrict(true);
  }, [districts, value.district]);

  const postalCode = value.postalCode ?? '';
  useEffect(() => {
    if (postalCode.length < 6) {
      setPin({ kind: 'idle' });
      return;
    }
    if (!PIN.test(postalCode)) {
      setPin({ kind: 'invalid' });
      return;
    }
    const ticket = ++lookup.current;
    setPin({ kind: 'checking' });
    geoApi.pincode(postalCode).then(
      (details) => {
        if (ticket !== lookup.current) return;
        setPin({ kind: 'found', details });
        if (typedPin.current) {
          typedPin.current = false;
          const patch: Partial<LocationValue> = { state: details.state };
          if (!details.districts.some((d) => same(d, value.district))) patch.district = details.district;
          const localities = details.offices.map((o) => o.name);
          if (!value.village && localities.length === 1) patch.village = localities[0];
          setOtherDistrict(false);
          onChange(patch);
        }
      },
      (e: unknown) => {
        if (ticket !== lookup.current) return;
        setPin(e instanceof ApiError && e.status === 404 ? { kind: 'notFound' } : { kind: 'offline' });
      },
    );
  }, [postalCode]); // eslint-disable-line react-hooks/exhaustive-deps

  const details = pin.kind === 'found' ? pin.details : null;
  const localities = useMemo(() => [...new Set(details?.offices.map((o) => o.name) ?? [])], [details]);
  const cities = useMemo(() => [...new Set([...(details?.districts ?? []), ...localities])], [details, localities]);
  const stateMismatch = details && stateOption && !details.states.includes(stateOption) ? details.state : null;
  const districtMismatch = details && value.district && !stateMismatch
    && !details.districts.some((d) => same(d, value.district)) ? details.district : null;

  const onPin = (e: ChangeEvent<HTMLInputElement>) => {
    typedPin.current = true;
    onChange({ postalCode: e.target.value.replace(/\D/g, '').slice(0, 6) });
  };
  const onState = (e: ChangeEvent<HTMLSelectElement>) => {
    setOtherDistrict(false);
    onChange({ state: e.target.value, district: '' });
  };
  const onDistrict = (e: ChangeEvent<HTMLSelectElement>) => {
    if (e.target.value === OTHER) {
      setOtherDistrict(true);
      onChange({ district: '' });
    } else {
      onChange({ district: e.target.value });
    }
  };

  return (
    <div className="location-fields">
      <div className="grid-3">
        <label className="field">
          <span>PIN code</span>
          <input inputMode="numeric" autoComplete="postal-code" placeholder="6 digits, e.g. 302001" maxLength={6}
            value={postalCode} onChange={onPin} aria-invalid={pin.kind === 'notFound' || pin.kind === 'invalid'}
            aria-describedby={`${ids}-pin`} />
          <PinNote id={`${ids}-pin`} status={pin} pin={postalCode} />
        </label>

        <label className={`field ${required ? 'required' : ''}`}>
          <span>State</span>
          <select required={required} value={stateOption ?? value.state} onChange={onState}
            aria-invalid={!!stateMismatch} aria-describedby={`${ids}-state`}>
            <option value="">Select state</option>
            {value.state && !stateOption && <option value={value.state}>{value.state}</option>}
            {states.map((s) => <option key={s} value={s}>{s}</option>)}
          </select>
          {stateMismatch && (
            <small id={`${ids}-state`} className="field-note error">
              PIN {postalCode} is in {stateMismatch}.{' '}
              <button type="button" className="link" onClick={() => onChange({ state: stateMismatch, district: details!.district })}>
                Use {stateMismatch}
              </button>
            </small>
          )}
        </label>

        <label className="field">
          <span>District</span>
          {otherDistrict || districts.length === 0 ? (
            <input value={value.district ?? ''} autoComplete="address-level2" disabled={!value.state}
              placeholder={value.state ? 'Type the district' : 'Select a state first'}
              onChange={(e) => onChange({ district: e.target.value })} aria-describedby={`${ids}-district`} />
          ) : (
            <select value={districts.find((d) => same(d, value.district)) ?? ''} onChange={onDistrict}
              aria-describedby={`${ids}-district`}>
              <option value="">Select district</option>
              {districts.map((d) => <option key={d} value={d}>{d}</option>)}
              <option value={OTHER}>Other (not listed)…</option>
            </select>
          )}
          {districtMismatch ? (
            <small id={`${ids}-district`} className="field-note warn">
              PIN {postalCode} is in {districtMismatch} district.{' '}
              <button type="button" className="link" onClick={() => { setOtherDistrict(false); onChange({ district: districtMismatch }); }}>
                Use {districtMismatch}
              </button>
            </small>
          ) : otherDistrict && districts.length > 0 ? (
            <small id={`${ids}-district`}>
              <button type="button" className="link" onClick={() => { setOtherDistrict(false); onChange({ district: '' }); }}>
                Pick from the list
              </button>
            </small>
          ) : null}
        </label>
      </div>

      <div className="grid-3">
        {showCity && (
          <label className="field">
            <span>City / town</span>
            <input list={`${ids}-cities`} autoComplete="address-level2" value={value.city ?? ''}
              placeholder={cities.length ? 'Pick or type' : undefined} onChange={(e) => onChange({ city: e.target.value })} />
            <datalist id={`${ids}-cities`}>{cities.map((c) => <option key={c} value={c} />)}</datalist>
          </label>
        )}
        <label className="field">
          <span>{villageLabel}</span>
          <input list={`${ids}-localities`} autoComplete="address-level3" value={value.village ?? ''}
            placeholder={localities.length ? `${localities.length} localities for this PIN — pick or type` : undefined}
            onChange={(e) => onChange({ village: e.target.value })} />
          <datalist id={`${ids}-localities`}>{localities.map((l) => <option key={l} value={l} />)}</datalist>
        </label>
        <label className="field">
          <span>Tehsil</span>
          <input value={value.tehsil ?? ''} onChange={(e) => onChange({ tehsil: e.target.value })} />
        </label>
      </div>
    </div>
  );
}

function PinNote({ id, status, pin }: { id: string; status: PinStatus; pin: string }) {
  switch (status.kind) {
    case 'checking':
      return <small id={id} className="field-note">Looking up {pin}…</small>;
    case 'found': {
      const d = status.details;
      const offices = d.offices.length === 1 ? '1 post office' : `${d.offices.length} post offices`;
      return <small id={id} className="field-note ok">✓ {d.district}, {d.state} · {offices}</small>;
    }
    case 'notFound':
      return <small id={id} className="field-note error">PIN {pin} doesn't exist. Check the number.</small>;
    case 'invalid':
      return <small id={id} className="field-note error">A PIN has 6 digits and does not start with 0.</small>;
    case 'offline':
      return <small id={id} className="field-note">Couldn't check the PIN right now; it is checked when you save.</small>;
    default:
      return <small id={id}>Fills state and district for you.</small>;
  }
}

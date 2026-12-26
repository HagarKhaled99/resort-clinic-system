import { useState } from "react";
import { PinIcon } from "../../components/Icons";
import { findAddress, readDeviceLocation } from "../../utils/geolocation";
import LocationMap from "./LocationMap";
import { LOCATION_TEXT } from "./locationText";

const START = { latitude: 27.2579, longitude: 33.8116 }; // Hurghada: only where the empty map opens, never sent by itself

/**
 * The optional position of an emergency (owner: Salma): the phone's location (only after a tap and the browser's permission)
 * or a tap on the map; the reporter corrects and confirms it. Nothing here can stop a report – the written place is enough.
 * value: null | { latitude, longitude, accuracy, address, locationSource: 'DEVICE' | 'MAP', confirmed }
 */
function LocationPicker({ value, onChange, lang = "en" }) {
  const t = LOCATION_TEXT[lang] || LOCATION_TEXT.en;
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState("");
  const [problem, setProblem] = useState(""); // a key of LOCATION_TEXT
  const [mapDown, setMapDown] = useState(false);

  const useDevice = async () => {
    setBusy("device");
    setProblem("");
    const result = await readDeviceLocation();
    setBusy("");
    if (!result.ok) return setProblem(result.denied ? "denied" : "failed");
    onChange({ ...result.position, address: "", locationSource: "DEVICE", confirmed: false });
    return setOpen(true);
  };
  const move = (latitude, longitude) => {
    setProblem("");
    onChange({ latitude, longitude, accuracy: null, address: "", locationSource: "MAP", confirmed: false });
  };
  const address = async () => {
    setBusy("address");
    setProblem("");
    const found = await findAddress(value);
    setBusy("");
    if (found) onChange({ ...value, address: found });
    else setProblem("addressFailed");
  };
  const remove = () => { onChange(null); setOpen(false); setProblem(""); setMapDown(false); };

  return (
    <div className="emergency-location">
      <div className="emergency-location-actions">
        <button type="button" className="btn btn-outline btn-sm" onClick={useDevice} disabled={busy === "device"}>
          <PinIcon size={16} /> {busy === "device" ? t.finding : t.use}
        </button>
        {!open && <button type="button" className="btn btn-outline btn-sm" onClick={() => setOpen(true)}>{t.map}</button>}
      </div>
      <small>{t.hint}</small>
      {open && !mapDown && (
        <LocationMap latitude={value?.latitude ?? START.latitude} longitude={value?.longitude ?? START.longitude}
                     onMove={move} onError={() => setMapDown(true)} label={t.map} />
      )}
      {mapDown && <p className="emergency-location-problem" role="alert">{t.mapFailed}</p>}
      {problem && <p className="emergency-location-problem" role="alert">{t[problem]}</p>}
      {value && (
        <>
          <p className="emergency-location-value">
            <span dir="ltr">{value.latitude.toFixed(5)}, {value.longitude.toFixed(5)}</span>
            {value.accuracy ? ` (${t.accuracy(Math.round(value.accuracy))})` : ""}
            {value.address ? <><br />{value.address}</> : null}
          </p>
          <p className={value.confirmed ? "emergency-location-ok" : ""}>{value.confirmed ? t.confirmed : t.check}</p>
          <div className="emergency-location-actions">
            {!value.confirmed && <button type="button" className="btn btn-primary btn-sm" onClick={() => onChange({ ...value, confirmed: true })}>{t.confirm}</button>}
            {!value.address && <button type="button" className="btn btn-outline btn-sm" onClick={address} disabled={busy === "address"} title={t.addressNote}>{t.address}</button>}
            <button type="button" className="btn btn-outline btn-sm" onClick={remove}>{t.remove}</button>
          </div>
          {!value.address && <small>{t.addressNote}</small>}
        </>
      )}
    </div>
  );
}

export default LocationPicker;

import { useEffect, useRef } from "react";
import markerIcon from "../../vendor/leaflet/images/marker-icon.png";
import markerIcon2x from "../../vendor/leaflet/images/marker-icon-2x.png";
import markerShadow from "../../vendor/leaflet/images/marker-shadow.png";
import "../../vendor/leaflet/leaflet.css";

const TILES = "https://tile.openstreetmap.org/{z}/{x}/{y}.png";
const FAILED_TILES = 4; // so many map pictures without one success = the map service is not available

/**
 * An OpenStreetMap map with one pin (owner: Salma). Leaflet is loaded only when a map is opened.
 * onMove(latitude, longitude): the pin can be dragged, or the map tapped; without it the map is read-only.
 * onError(): the map or its pictures could not be loaded – the report never depends on it.
 */
function LocationMap({ latitude, longitude, onMove, onError, label = "Map" }) {
  const box = useRef(null);
  const map = useRef(null); // { map, marker }
  const latest = useRef({});
  latest.current = { latitude, longitude, onMove, onError };

  useEffect(() => {
    let alive = true;
    import("../../vendor/leaflet/leaflet").then((L) => {
      if (!alive || !box.current) return;
      const { latitude: lat, longitude: lng } = latest.current;
      const view = L.map(box.current).setView([lat, lng], 16);
      let loaded = 0;
      let failed = 0;
      L.tileLayer(TILES, { maxZoom: 19, attribution: '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>' })
        .on("tileload", () => { loaded += 1; })
        .on("tileerror", () => { failed += 1; if (!loaded && failed === FAILED_TILES) latest.current.onError?.(); })
        .addTo(view);
      const marker = L.marker([lat, lng], {
        draggable: Boolean(latest.current.onMove),
        icon: L.icon({ iconUrl: markerIcon, iconRetinaUrl: markerIcon2x, shadowUrl: markerShadow, iconSize: [25, 41], iconAnchor: [12, 41], shadowSize: [41, 41] }),
      }).addTo(view);
      const moved = ({ lat: a, lng: b }) => latest.current.onMove?.(a, b);
      marker.on("dragend", () => moved(marker.getLatLng()));
      view.on("click", (e) => moved(e.latlng.wrap()));
      map.current = { view, marker };
    }).catch(() => alive && latest.current.onError?.());
    return () => {
      alive = false;
      map.current?.view.remove();
      map.current = null;
    };
  }, []);

  useEffect(() => {
    if (!map.current) return;
    map.current.marker.setLatLng([latitude, longitude]);
    map.current.view.panTo([latitude, longitude]);
  }, [latitude, longitude]);

  return <div ref={box} className="emergency-map" role="application" aria-label={label} dir="ltr" />;
}

export default LocationMap;

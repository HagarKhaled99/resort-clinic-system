import React from 'react';
import ReactDOM from 'react-dom/client';
import './index.css';
import App from './App';
import { watchPhoneTables } from './utils/phoneTables';
import { registerServiceWorker } from './utils/push';

const root = ReactDOM.createRoot(document.getElementById('root'));
watchPhoneTables(); // wide tables become cards on phones
registerServiceWorker(); // emergency alerts on the doctor's phone (public/sw.js)
root.render(
  <React.StrictMode>
    <App />
  </React.StrictMode>
);


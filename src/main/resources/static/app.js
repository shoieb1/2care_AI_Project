/**
 * 2Care.AI — Frontend Application
 * Real-time voice agent client with WebSocket, Web Speech API, and UI management.
 */

const state = {
  ws: null, sessionActive: false, sessionId: null,
  selectedPatientId: null, selectedLanguage: 'en',
  isRecording: false, isSpeaking: false,
  recognition: null, synth: window.speechSynthesis,
  ttsProvider: 'browser', audioQueue: [], patients: [],
};
const SPEECH_LANG_MAP = { en: 'en-IN', hi: 'hi-IN', ta: 'ta-IN' };

document.addEventListener('DOMContentLoaded', () => {
  initTabs(); initControls(); loadPatients(); loadDashboard(); loadCampaigns(); connectWebSocket();
});

function initTabs() {
  document.querySelectorAll('.nav-tab').forEach(tab => {
    tab.addEventListener('click', () => {
      const target = tab.dataset.tab;
      document.querySelectorAll('.nav-tab').forEach(t => t.classList.remove('active'));
      document.querySelectorAll('.panel').forEach(p => p.classList.remove('active'));
      tab.classList.add('active');
      document.getElementById(`panel-${target}`).classList.add('active');
      if (target === 'dashboard') loadDashboard();
      if (target === 'campaigns') loadCampaigns();
    });
  });
  const brandHome = document.getElementById('nav-brand-home');
  if (brandHome) {
    brandHome.addEventListener('click', () => {
      document.querySelectorAll('.nav-tab').forEach(t => t.classList.remove('active'));
      document.querySelectorAll('.panel').forEach(p => p.classList.remove('active'));
      document.getElementById('btn-tab-voice').classList.add('active');
      document.getElementById('panel-voice').classList.add('active');
    });
  }
}

function initControls() {
  document.getElementById('btn-start').addEventListener('click', startSession);
  document.getElementById('btn-end').addEventListener('click', endSession);
  document.getElementById('btn-mic').addEventListener('click', toggleMic);
  document.getElementById('btn-interrupt').addEventListener('click', interruptResponse);
  const textInput = document.getElementById('text-input');
  const btnSend = document.getElementById('btn-send');
  textInput.addEventListener('keydown', e => { if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); sendTextMessage(); } });
  btnSend.addEventListener('click', sendTextMessage);
  document.querySelectorAll('.lang-pill').forEach(pill => {
    pill.addEventListener('click', () => {
      document.querySelectorAll('.lang-pill').forEach(p => p.classList.remove('active'));
      pill.classList.add('active');
      state.selectedLanguage = pill.dataset.lang;
      if (state.sessionActive && state.ws) {
        state.ws.send(JSON.stringify({ type: 'set_language', language: state.selectedLanguage }));
      }
    });
  });
  document.getElementById('patient-select').addEventListener('change', e => {
    const val = e.target.value;
    state.selectedPatientId = val || null;
    const info = document.getElementById('patient-info');
    if (val && state.patients.length) {
      const p = state.patients.find(x => x.id === val);
      if (p) {
        document.getElementById('p-name').textContent = p.name;
        document.getElementById('p-phone').textContent = p.phone;
        document.getElementById('p-lang').textContent = { en: 'English', hi: 'Hindi', ta: 'Tamil' }[p.language_preference] || p.language_preference;
        info.classList.remove('hidden');
        const lang = p.language_preference || 'en';
        state.selectedLanguage = lang;
        document.querySelectorAll('.lang-pill').forEach(pill => {
          pill.classList.toggle('active', pill.dataset.lang === lang);
        });
      }
    } else { info.classList.add('hidden'); }
  });
  document.getElementById('btn-create-reminder').addEventListener('click', () => createCampaign('reminder'));
  document.getElementById('btn-create-followup').addEventListener('click', () => createCampaign('followup'));
}

function connectWebSocket() {
  const protocol = location.protocol === 'https:' ? 'wss' : 'ws';
  const url = `${protocol}://${location.host}/ws/voice`;
  state.ws = new WebSocket(url);
  state.ws.onopen = () => { setConnectionStatus(true); };
  state.ws.onclose = () => { setConnectionStatus(false); setTimeout(connectWebSocket, 3000); };
  state.ws.onerror = () => { setOrbStatus('Connection error. Retrying...'); };
  state.ws.onmessage = (event) => {
    try { handleServerMessage(JSON.parse(event.data)); } catch (e) { console.error('[WS] Parse error:', e); }
  };
}

function setConnectionStatus(online) {
  document.getElementById('connection-indicator').className = `status-dot ${online ? 'online' : 'offline'}`;
  document.getElementById('connection-text').textContent = online ? 'Connected' : 'Disconnected';
}

function handleServerMessage(msg) {
  switch (msg.type) {
    case 'session_started':
      state.sessionId = msg.session_id;
      state.ttsProvider = msg.tts_provider || 'browser';
      document.getElementById('session-id').textContent = msg.session_id;
      document.getElementById('session-info').classList.remove('hidden');
      enableInput(true); setOrb('idle'); setOrbStatus('Listening — tap mic or type');
      if (msg.greeting) { addTranscriptMessage('assistant', msg.greeting); if (state.ttsProvider === 'browser') speakBrowser(msg.greeting, msg.language || state.selectedLanguage); }
      break;
    case 'transcript':
      setOrb('idle'); setOrbStatus('Listening...');
      if (msg.role === 'assistant') {
          msg.text = cleanAssistantText(msg.text);
      }
      addTranscriptMessage(msg.role || 'assistant', msg.text);
      if (msg.role === 'assistant' && state.ttsProvider === 'browser') speakBrowser(msg.text, msg.language || state.selectedLanguage);
      break;
    case 'text_response':
      setOrb('speaking'); setOrbStatus('Speaking...');
      msg.text = cleanAssistantText(msg.text);
      addTranscriptMessage('assistant', msg.text);
      updateLatencyDisplay(msg.latency);
      if (state.ttsProvider === 'browser') speakBrowser(msg.text, msg.language || state.selectedLanguage);
      break;
    case 'audio': case 'audio_response':
      setOrb('speaking'); playAudioBase64(msg.data || msg.audio, msg.format || 'mp3');
      break;
    case 'control':
      if (msg.action === 'session_ended') { endSessionUI(); addTranscriptMessage('system', 'Session ended'); }
      break;
    case 'thinking': setOrb('thinking'); setOrbStatus('Thinking...'); break;
    case 'error': addTranscriptMessage('system', `Error: ${msg.message}`); setOrb('idle'); break;
    case 'outbound_call': handleOutboundCall(msg); break;
  }
}

function startSession() {
  if (!state.ws || state.ws.readyState !== WebSocket.OPEN) { alert('Not connected to server.'); return; }
  state.ws.send(JSON.stringify({ type: 'start_session', patient_id: state.selectedPatientId || undefined }));
  state.sessionActive = true;
  document.getElementById('btn-start').classList.add('hidden');
  document.getElementById('btn-end').classList.remove('hidden');
  clearTranscript();
}

function endSession() {
  if (state.ws && state.ws.readyState === WebSocket.OPEN) state.ws.send(JSON.stringify({ type: 'end_session' }));
  stopMic(); stopSpeaking(); endSessionUI();
}

function endSessionUI() {
  state.sessionActive = false; state.sessionId = null;
  document.getElementById('btn-start').classList.remove('hidden');
  document.getElementById('btn-end').classList.add('hidden');
  document.getElementById('session-info').classList.add('hidden');
  enableInput(false); setOrb('idle'); setOrbStatus('Press Start to begin');
}

function enableInput(enabled) {
  const mic = document.getElementById('btn-mic');
  mic.disabled = !enabled; mic.classList.toggle('disabled', !enabled);
  document.getElementById('text-input').disabled = !enabled;
  document.getElementById('btn-send').disabled = !enabled;
}

function toggleMic() { if (state.isRecording) stopMic(); else startMic(); }

function startMic() {
  if (!('webkitSpeechRecognition' in window || 'SpeechRecognition' in window)) { alert('Speech recognition not supported.'); return; }
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  state.recognition = new SR();
  state.recognition.lang = SPEECH_LANG_MAP[state.selectedLanguage] || 'en-IN';
  state.recognition.interimResults = true; state.recognition.continuous = false; state.recognition.maxAlternatives = 1;
  state.recognition.onstart = () => { state.isRecording = true; document.getElementById('btn-mic').classList.add('recording'); setOrb('listening'); setOrbStatus('Listening...'); stopSpeaking(); };
  state.recognition.onresult = (event) => {
    let final = '', interim = '';
    for (let i = event.resultIndex; i < event.results.length; i++) { if (event.results[i].isFinal) final += event.results[i][0].transcript; else interim += event.results[i][0].transcript; }
    if (interim) setOrbStatus(`"${interim}"`);
    if (final) sendVoiceMessage(final.trim());
  };
  state.recognition.onerror = (event) => { if (event.error !== 'no-speech') setOrbStatus('Mic error — try again'); stopMic(); };
  state.recognition.onend = () => { stopMic(); };
  state.recognition.start();
}

function stopMic() {
  if (state.recognition) try { state.recognition.stop(); } catch (e) {}
  state.isRecording = false;
  document.getElementById('btn-mic').classList.remove('recording');
  if (state.sessionActive) { setOrb('idle'); setOrbStatus('Tap mic or type'); }
}

function sendVoiceMessage(text) {
  if (!text || !state.ws || state.ws.readyState !== WebSocket.OPEN) return;
  addTranscriptMessage('user', text);
  state.ws.send(JSON.stringify({ type: 'text_message', text, speech_end_ts: Date.now() / 1000 }));
  stopMic();
}

function sendTextMessage() {
  const input = document.getElementById('text-input');
  const text = input.value.trim();
  if (!text || !state.sessionActive) return;
  addTranscriptMessage('user', text);
  state.ws.send(JSON.stringify({ type: 'text_message', text, speech_end_ts: Date.now() / 1000 }));
  input.value = '';
}

function speakBrowser(text, language) {
  if (!state.synth) return; stopSpeaking();
  const u = new SpeechSynthesisUtterance(text);
  u.lang = SPEECH_LANG_MAP[language] || 'en-IN'; u.rate = 1.0; u.pitch = 1.0;
  u.onstart = () => { state.isSpeaking = true; setOrb('speaking'); document.getElementById('btn-interrupt').classList.remove('hidden'); };
  u.onend = () => { state.isSpeaking = false; setOrb('idle'); setOrbStatus('Tap mic or type'); document.getElementById('btn-interrupt').classList.add('hidden'); };
  state.synth.speak(u);
}

function playAudioBase64(base64, format) {
  const binary = atob(base64); const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  const blob = new Blob([bytes], { type: `audio/${format}` }); const url = URL.createObjectURL(blob);
  const audio = new Audio(url);
  audio.onplay = () => { state.isSpeaking = true; document.getElementById('btn-interrupt').classList.remove('hidden'); };
  audio.onended = () => { state.isSpeaking = false; setOrb('idle'); setOrbStatus('Tap mic or type'); document.getElementById('btn-interrupt').classList.add('hidden'); URL.revokeObjectURL(url); };
  audio.play().catch(e => console.error('Audio play failed:', e));
  state.currentAudio = audio;
}

function stopSpeaking() {
  if (state.synth) state.synth.cancel();
  if (state.currentAudio) { state.currentAudio.pause(); state.currentAudio = null; }
  state.isSpeaking = false; document.getElementById('btn-interrupt').classList.add('hidden');
}

function interruptResponse() {
  stopSpeaking();
  if (state.ws && state.ws.readyState === WebSocket.OPEN) state.ws.send(JSON.stringify({ type: 'interrupt' }));
  setOrb('idle'); setOrbStatus('Response interrupted');
}

function setOrb(mode) { document.getElementById('voice-orb').className = `voice-orb ${mode}`; }
function setOrbStatus(text) { document.getElementById('orb-status').textContent = text; }

function addTranscriptMessage(role, text) {
  const container = document.getElementById('transcript');
  const empty = container.querySelector('.transcript-empty'); if (empty) empty.remove();
  const div = document.createElement('div'); div.className = `msg ${role}`;
  const label = document.createElement('div'); label.className = 'msg-label';
  label.textContent = role === 'user' ? 'You' : role === 'assistant' ? '2Care AI' : 'System';
  div.appendChild(label);
  const content = document.createElement('div'); content.textContent = text; div.appendChild(content);
  container.appendChild(div); container.scrollTop = container.scrollHeight;
}

function clearTranscript() {
  document.getElementById('transcript').innerHTML = `<div class="transcript-empty"><svg width="48" height="48" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1" opacity="0.3"><path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/></svg><p>Conversation will appear here</p></div>`;
}

function cleanAssistantText(text) {
  if (!text) return text;
  let cleaned = text;
  
  // 1. Remove markdown code blocks
  cleaned = cleaned.replace(/```[\s\S]*?```/g, '');
  
  // 2. Remove leaked tool tags like (function=...) or <function=...> or call:...
  // Uses [\s\S] instead of . to match across newlines
  cleaned = cleaned.replace(/[<(\[]?\s*(?:function|call)\s*[:=][\s\S]*$/i, '');
  
  // 3. Remove raw JSON blocks that look like tool executions
  cleaned = cleaned.replace(/\{\s*"function"[\s\S]*$/i, '');
  
  // 4. Remove any other trailing parenthesis/brackets that might contain JSON
  cleaned = cleaned.replace(/\(\s*\{[\s\S]*?\}\s*\)/g, '');
  
  cleaned = cleaned.trim();
  
  // If the cleaning removed everything (meaning the entire message was a code block),
  // return a fallback message rather than displaying an empty bubble.
  return cleaned || "Okay, I'm processing your request.";
}

/**
 * Renders an outbound call notification bubble in the transcript and speaks
 * the confirmation message via browser TTS.
 */
function handleOutboundCall(msg) {
  const container = document.getElementById('transcript');
  const empty = container.querySelector('.transcript-empty'); if (empty) empty.remove();

  // Status icon and color
  const statusIcon = msg.status === 'confirmed' ? '✅' : msg.status === 'cancelled' ? '❌' : '🔄';
  const statusColor = msg.status === 'confirmed' ? '#00e5b4' : msg.status === 'cancelled' ? '#ff4d6a' : '#f59e0b';

  const div = document.createElement('div');
  div.className = 'msg call-notification';
  div.style.cssText = `background: linear-gradient(135deg, rgba(0,229,180,0.08), rgba(0,229,180,0.02));
    border: 1px solid ${statusColor}44;
    border-left: 3px solid ${statusColor};
    border-radius: 10px; padding: 12px 16px; margin: 8px 0;`;
  div.innerHTML = `
    <div style="display:flex;align-items:center;gap:10px;margin-bottom:6px;">
      <span style="font-size:20px">📞</span>
      <span style="font-weight:600;color:${statusColor};font-size:13px;letter-spacing:0.5px;">OUTBOUND CALL ${statusIcon}</span>
      <span style="margin-left:auto;font-size:11px;color:rgba(255,255,255,0.4);">${msg.phone}</span>
    </div>
    <div style="font-size:13px;color:rgba(255,255,255,0.85);line-height:1.5;">🏥 <strong>${msg.hospital}</strong> &nbsp;·&nbsp; 👨‍⚕️ <strong>${msg.doctor}</strong></div>
    <div style="font-size:12px;color:rgba(255,255,255,0.6);margin-top:6px;font-style:italic;">${msg.message}</div>
  `;
  container.appendChild(div);
  container.scrollTop = container.scrollHeight;

  // Speak the call message via browser TTS
  if (state.synth) {
    setTimeout(() => {
      const u = new SpeechSynthesisUtterance(msg.message);
      u.lang = 'en-IN'; u.rate = 0.95; u.pitch = 1.0;
      state.synth.speak(u);
    }, 800); // slight delay so previous speech finishes
  }
}



function updateLatencyDisplay(latency) {
  if (!latency) return;
  const val = document.getElementById('latency-value'); const badge = document.getElementById('latency-badge'); const stages = document.getElementById('latency-stages');
  val.textContent = Math.round(latency.total_ms);
  val.style.color = latency.met_target ? 'var(--accent-teal)' : 'var(--accent-red)';
  badge.textContent = latency.met_target ? '✓ Target Met' : '⚠ Target Exceeded';
  badge.className = `latency-badge ${latency.met_target ? '' : 'exceeded'}`;
  if (latency.stages) { stages.innerHTML = latency.stages.map(s => `<div class="latency-stage"><span>${s.stage}</span><span>${s.duration_ms}ms</span></div>`).join(''); }
}

async function loadPatients() {
  try {
    const res = await fetch('/api/patients'); const data = await res.json();
    state.patients = data.patients || [];
    const select = document.getElementById('patient-select');
    state.patients.forEach(p => { const opt = document.createElement('option'); opt.value = p.id; opt.textContent = `${p.name} (${p.phone})`; select.appendChild(opt); });
  } catch (e) { console.error('Failed to load patients:', e); }
}

async function loadDashboard() {
  try {
    const latRes = await fetch('/api/latency'); const lat = await latRes.json();
    if (lat.count > 0) {
      document.getElementById('dash-avg').textContent = lat.avg_total;
      document.getElementById('dash-count').textContent = lat.count;
      const minEl = document.getElementById('dash-min'); if (minEl) minEl.textContent = lat.min_total;
      const maxEl = document.getElementById('dash-max'); if (maxEl) maxEl.textContent = lat.max_total;
      const metEl = document.getElementById('dash-met'); if (metEl) metEl.textContent = lat.target_met_pct + '%';
    }
    const docRes = await fetch('/api/doctors'); const docs = await docRes.json();
    const docList = document.getElementById('doctors-list'); docList.innerHTML = '';
    (docs.doctors || []).forEach(d => {
      const daysHtml = (d.available_days || []).map(day =>
        `<span style="display:inline-block;background:rgba(0,229,180,0.12);color:#00e5b4;border-radius:4px;padding:1px 7px;font-size:10px;margin:1px;">${day.substring(0,3)}</span>`
      ).join('');
      const hoursDisplay = d.available_hours ? d.available_hours.replace('-', ' – ') : '';
      docList.innerHTML += `<div class="data-item" style="flex-direction:column;align-items:flex-start;gap:5px;">
        <div style="display:flex;justify-content:space-between;width:100%;align-items:center;">
          <span class="data-item-name">${d.name}</span>
          <span class="data-item-detail" style="font-size:11px;">${d.consultation_duration_min}min · ${d.languages}</span>
        </div>
        <div style="font-size:11px;color:rgba(255,255,255,0.55);margin-bottom:2px;">${d.specialty}</div>
        <div style="display:flex;flex-wrap:wrap;gap:2px;align-items:center;">${daysHtml}<span style="font-size:10px;color:rgba(255,255,255,0.4);margin-left:6px;">🕐 ${hoursDisplay}</span></div>
      </div>`;
    });
    const healthRes = await fetch('/api/health'); const health = await healthRes.json();
    const configList = document.getElementById('system-config'); configList.innerHTML = '';
    const cfg = health.config || {};
    Object.entries(cfg).forEach(([k, v]) => { configList.innerHTML += `<div class="data-item"><span>${k}</span><span>${v}</span></div>`; });
  } catch (e) { console.error('Dashboard load error:', e); }
}

async function loadCampaigns() {
  try {
    const res = await fetch('/api/campaigns'); const data = await res.json();
    const list = document.getElementById('campaign-list'); list.innerHTML = '';
    const campaigns = data.campaigns || [];
    if (campaigns.length === 0) { list.innerHTML = '<p class="trace-empty">No campaigns yet.</p>'; return; }
    campaigns.forEach(c => {
      list.innerHTML += `<div class="data-item"><div><span class="data-item-name">${c.name}</span><br><span class="data-item-detail">${c.campaignType} | ${c.status}</span></div><span class="data-item-detail">${c.status}</span></div>`;
    });
  } catch (e) { console.error('Campaign load error:', e); }
}

async function createCampaign(type) {
  try {
    let url;
    if (type === 'reminder') { const days = document.getElementById('reminder-days').value; url = `/api/campaigns/reminder?days_ahead=${days}`; }
    else { const days = document.getElementById('followup-days').value; url = `/api/campaigns/followup?days_after=${days}`; }
    const res = await fetch(url, { method: 'POST' }); const data = await res.json();
    alert(data.message || 'Campaign created!'); loadCampaigns();
  } catch (e) { alert('Failed to create campaign'); }
}

async function executeCampaign(id) {
  try {
    const res = await fetch(`/api/campaigns/${id}/execute`, { method: 'POST' });
    const data = await res.json();
    alert(`Campaign executed!`); loadCampaigns();
  } catch (e) { alert('Failed to execute campaign'); }
}

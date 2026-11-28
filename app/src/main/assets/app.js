(() => {
  const $ = (id) => document.getElementById(id);
  const state = {
    mode: 'socratic',
    startedAt: 0,
    timer: null,
    listening: false,
    speaking: false,
    messages: [],
    pending: new Map(),
    material: '',
    subject: ''
  };

  const settings = () => ({
    base: localStorage.getItem('apiBase') || 'https://openrouter.ai/api/v1',
    model: localStorage.getItem('apiModel') || 'openrouter/free',
    key: localStorage.getItem('apiKey') || ''
  });

  function openSettings() {
    const current = settings();
    $('apiBase').value = current.base;
    $('apiModel').value = current.model;
    $('apiKey').value = current.key;
    $('settingsDialog').showModal();
  }

  function saveSettings(event) {
    event.preventDefault();
    localStorage.setItem('apiBase', $('apiBase').value.trim());
    localStorage.setItem('apiModel', $('apiModel').value.trim());
    localStorage.setItem('apiKey', $('apiKey').value.trim());
    $('settingsDialog').close();
  }

  function addMessage(role, text) {
    state.messages.push({ role, content: text });
    const item = document.createElement('div');
    item.className = `message ${role === 'user' ? 'user' : 'tutor'}`;
    if (role !== 'user') {
      const who = document.createElement('span');
      who.className = 'who';
      who.textContent = 'LIBRETUTOR';
      item.appendChild(who);
    }
    item.appendChild(document.createTextNode(text));
    $('messages').appendChild(item);
    $('messages').scrollTop = $('messages').scrollHeight;
  }

  function systemPrompt() {
    const modes = {
      socratic: 'Guía al estudiante con preguntas breves. No des toda la respuesta de inmediato; detecta su comprensión y ofrece una pista por vez.',
      explain: 'Explica con lenguaje claro, analogías simples y pasos numerados. Comprueba al final si se entendió.',
      exam: 'Actúa como preparador de examen: pregunta, espera respuesta, corrige con amabilidad y enfócate en errores frecuentes.'
    };
    return `Sos LibreTutor, un tutor educativo paciente. Respondé en el idioma del estudiante. ${modes[state.mode]} ` +
      `Basate primero en el MATERIAL DEL CURSO delimitado abajo. Si algo no aparece allí, aclaralo antes de usar conocimiento general. ` +
      `No inventes citas ni datos. Mantené cada turno por debajo de 140 palabras, salvo que pidan detalle. ` +
      `Usá títulos cortos y listas cuando ayuden.\n\nMATERIAL DEL CURSO (${state.subject || 'sin título'}):\n---\n${state.material.slice(0, 14000)}\n---`;
  }

  function ask(text) {
    const trimmed = text.trim();
    if (!trimmed) return;
    addMessage('user', trimmed);
    $('thinking').classList.remove('hidden');
    const id = `${Date.now()}-${Math.random().toString(16).slice(2)}`;
    const config = settings();
    const payload = [{ role: 'system', content: systemPrompt() }, ...state.messages.slice(-12)];
    state.pending.set(id, true);
    if (window.LibreTutorNative) {
      window.LibreTutorNative.chat(id, config.base, config.key, config.model, JSON.stringify(payload));
    } else {
      $('thinking').classList.add('hidden');
      addMessage('assistant', 'Esta función necesita la aplicación Android.');
    }
  }

  function updateBoard(answer) {
    const welcome = document.querySelector('.board-welcome');
    if (welcome) welcome.remove();
    const chunks = answer.split(/\n+/).map(x => x.replace(/^[-*#\d.)\s]+/, '').trim()).filter(x => x.length > 18).slice(0, 3);
    chunks.forEach((chunk, index) => {
      const card = document.createElement('article');
      card.className = `board-card ${index === 0 ? 'key' : ''}`;
      const title = document.createElement('h3');
      title.textContent = index === 0 ? 'Idea clave' : `Paso ${index + 1}`;
      const body = document.createElement('p');
      body.textContent = chunk.slice(0, 280);
      card.append(title, body);
      $('board').appendChild(card);
    });
    $('board').scrollTop = $('board').scrollHeight;
  }

  function speak(text) {
    if (!window.LibreTutorNative) return;
    const clean = text.replace(/[*_#`]/g, '').replace(/\n+/g, '. ');
    state.speaking = true;
    window.LibreTutorNative.speak(clean.slice(0, 1400));
  }

  function startSession() {
    state.material = $('material').value.trim();
    state.subject = $('subject').value.trim();
    if (state.material.length < 40) {
      $('material').focus();
      $('material').setCustomValidity('Pegá al menos unas líneas de material para empezar.');
      $('material').reportValidity();
      return;
    }
    $('material').setCustomValidity('');
    const config = settings();
    if (!config.base || !config.model) { openSettings(); return; }
    $('setupScreen').classList.add('hidden');
    $('liveScreen').classList.remove('hidden');
    $('sessionSubject').textContent = state.subject || 'Material personalizado';
    state.startedAt = Date.now();
    state.timer = setInterval(updateTimer, 1000);
    const greeting = state.mode === 'socratic'
      ? '¡Listo! Empecemos por lo esencial: ¿qué parte de este tema te resulta más confusa?'
      : '¡Listo! Contame qué querés entender primero y lo trabajamos paso a paso.';
    addMessage('assistant', greeting);
    speak(greeting);
  }

  function stopSession() {
    if (state.timer) clearInterval(state.timer);
    if (window.LibreTutorNative) {
      window.LibreTutorNative.stopListening();
      window.LibreTutorNative.stopSpeaking();
    }
    state.messages = [];
    $('messages').replaceChildren();
    $('liveScreen').classList.add('hidden');
    $('setupScreen').classList.remove('hidden');
  }

  function updateTimer() {
    const elapsed = Math.floor((Date.now() - state.startedAt) / 1000);
    $('timer').textContent = `${String(Math.floor(elapsed / 60)).padStart(2, '0')}:${String(elapsed % 60).padStart(2, '0')}`;
  }

  function toggleMic() {
    if (!window.LibreTutorNative) return;
    if (state.listening) window.LibreTutorNative.stopListening();
    else {
      window.LibreTutorNative.stopSpeaking();
      window.LibreTutorNative.listen();
    }
  }

  window.LibreTutor = {
    onNative(event, payload) {
      if (event === 'listening') {
        state.listening = payload === 'true';
        $('micButton').classList.toggle('listening', state.listening);
        $('micLabel').textContent = state.listening ? 'Escuchando…' : 'Tocar para hablar';
      } else if (event === 'speechPartial') {
        $('micLabel').textContent = payload.slice(0, 30) || 'Escuchando…';
      } else if (event === 'speechResult') {
        state.listening = false;
        $('micButton').classList.remove('listening');
        $('micLabel').textContent = 'Tocar para hablar';
        ask(payload);
      } else if (event === 'speechError') {
        state.listening = false;
        $('micButton').classList.remove('listening');
        $('micLabel').textContent = 'Tocar para hablar';
        addMessage('assistant', payload);
      } else if (event === 'chatResult') {
        const result = JSON.parse(payload);
        state.pending.delete(result.id);
        $('thinking').classList.add('hidden');
        addMessage('assistant', result.content);
        updateBoard(result.content);
        speak(result.content);
      } else if (event === 'chatError') {
        const result = JSON.parse(payload);
        state.pending.delete(result.id);
        $('thinking').classList.add('hidden');
        addMessage('assistant', `No pude conectar con la API: ${result.message}. Revisá la configuración con ⚙.`);
      }
    }
  };

  $('settingsButton').addEventListener('click', openSettings);
  $('saveSettings').addEventListener('click', saveSettings);
  $('material').addEventListener('input', () => $('materialCount').textContent = `${$('material').value.length} caracteres`);
  $('exampleButton').addEventListener('click', () => {
    $('subject').value = 'Fotosíntesis';
    $('material').value = 'La fotosíntesis transforma energía luminosa en energía química. Ocurre principalmente en los cloroplastos. En las reacciones luminosas, la clorofila absorbe luz, se produce ATP y NADPH y se libera oxígeno al dividir agua. En el ciclo de Calvin, la planta usa ATP y NADPH para fijar dióxido de carbono y formar azúcares. La ecuación general simplificada es: 6 CO₂ + 6 H₂O + luz → C₆H₁₂O₆ + 6 O₂.';
    $('material').dispatchEvent(new Event('input'));
  });
  document.querySelectorAll('.mode').forEach(button => button.addEventListener('click', () => {
    document.querySelectorAll('.mode').forEach(x => x.classList.remove('active'));
    button.classList.add('active');
    state.mode = button.dataset.mode;
  }));
  $('startButton').addEventListener('click', startSession);
  $('backButton').addEventListener('click', stopSession);
  $('micButton').addEventListener('click', toggleMic);
  $('muteButton').addEventListener('click', () => window.LibreTutorNative && window.LibreTutorNative.stopSpeaking());
  $('keyboardButton').addEventListener('click', () => { $('textForm').classList.toggle('hidden'); $('messageInput').focus(); });
  $('textForm').addEventListener('submit', event => { event.preventDefault(); const value = $('messageInput').value; $('messageInput').value = ''; ask(value); });
  $('clearBoard').addEventListener('click', () => $('board').innerHTML = '<div class="board-welcome"><span>✎</span><b>Pizarra limpia</b><p>Las próximas ideas aparecerán acá.</p></div>');
})();

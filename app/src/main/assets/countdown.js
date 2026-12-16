/* The clock uses a stored deadline, never a count of rendered ticks. */
const SEVEN_DAYS_POSTGAME_KEY='sevendays.postgame.v1';
const SEVEN_DAYS_TIMER_KEY='sevendays.timer.v1';

function readSevenDaysPostGame(){
  try{
    const value=JSON.parse(localStorage.getItem(SEVEN_DAYS_POSTGAME_KEY));
    if(value&&value.unlocked===true)return {unlocked:true,view:value.view==='timer'?'timer':'game'};
  }catch(e){
    console.warn('Post-game state unavailable',e);
  }
  return {unlocked:false,view:'game'};
}

function writeSevenDaysPostGame(value){
  try{
    localStorage.setItem(SEVEN_DAYS_POSTGAME_KEY,JSON.stringify(value));
    return true;
  }catch(e){
    console.warn('Post-game state could not be saved',e);
    return false;
  }
}

/* The custom timer is independent of the Seven Days countdown and gift flow. */
function createSevenDaysCustomTimer(onExit){
  const maxDays=99,maxHours=23,maxMinutes=59,maxSeconds=59;
  const maxDuration=((maxDays*24+maxHours)*60+maxMinutes)*60+maxSeconds;
  const maxMs=maxDuration*1000;
  const stage=document.getElementById('customTimerStage');
  const clock=document.getElementById('customTimerClock');
  const ending=document.getElementById('customTimerEnding');
  const error=document.getElementById('customTimerError');
  const startButton=document.getElementById('customTimerStart');
  const pauseButton=document.getElementById('customTimerPause');
  const resumeButton=document.getElementById('customTimerResume');
  const stopButton=document.getElementById('customTimerStop');
  const resetButton=document.getElementById('customTimerReset');
  const repeatButton=document.getElementById('customTimerRepeat');
  const newButton=document.getElementById('customTimerNew');
  const menuButton=document.getElementById('customTimerMenu');
  const fields={
    days:{value:document.getElementById('timerDays'),up:document.getElementById('timerDaysUp'),down:document.getElementById('timerDaysDown'),max:maxDays},
    hours:{value:document.getElementById('timerHours'),up:document.getElementById('timerHoursUp'),down:document.getElementById('timerHoursDown'),max:maxHours},
    minutes:{value:document.getElementById('timerMinutes'),up:document.getElementById('timerMinutesUp'),down:document.getElementById('timerMinutesDown'),max:maxMinutes},
    seconds:{value:document.getElementById('timerSeconds'),up:document.getElementById('timerSecondsUp'),down:document.getElementById('timerSecondsDown'),max:maxSeconds}
  };
  let state=null,tick,audioContext;

  function idleState(durationMs=0){
    return {phase:'idle',durationMs,deadline:null,remainingMs:0,rare:null};
  }

  function save(value){
    try{
      localStorage.setItem(SEVEN_DAYS_TIMER_KEY,JSON.stringify(value));
      return true;
    }catch(e){
      console.warn('Custom timer state could not be saved',e);
      return false;
    }
  }

  function read(){
    try{
      const value=JSON.parse(localStorage.getItem(SEVEN_DAYS_TIMER_KEY));
      if(!value||typeof value!=='object')return null;
      const durationMs=Number.isSafeInteger(value.durationMs)&&value.durationMs>=0&&value.durationMs<=maxMs?
        value.durationMs:null;
      if(durationMs===null)return null;
      if(value.phase==='idle')return idleState(durationMs);
      if(typeof value.rare!=='boolean')return null;
      if(value.phase==='running'&&Number.isSafeInteger(value.deadline)&&value.deadline>0){
        return {phase:'running',durationMs,deadline:value.deadline,remainingMs:0,rare:value.rare};
      }
      if(value.phase==='paused'&&Number.isSafeInteger(value.remainingMs)&&
        value.remainingMs>0&&value.remainingMs<=durationMs){
        return {phase:'paused',durationMs,deadline:null,remainingMs:value.remainingMs,rare:value.rare};
      }
      if(value.phase==='finished'){
        return {phase:'finished',durationMs,deadline:Number.isSafeInteger(value.deadline)?value.deadline:0,
          remainingMs:0,rare:value.rare};
      }
    }catch(e){
      console.warn('Custom timer state unavailable',e);
    }
    return null;
  }

  function partsFromSeconds(totalSeconds){
    const seconds=Math.max(0,Math.min(maxDuration,totalSeconds));
    return {
      days:Math.floor(seconds/86400),
      hours:Math.floor(seconds/3600)%24,
      minutes:Math.floor(seconds/60)%60,
      seconds:seconds%60
    };
  }

  function showParts(parts){
    for(const [name,field] of Object.entries(fields)){
      const text=String(parts[name]).padStart(2,'0');
      if(field.value.textContent!==text)field.value.textContent=text;
      field.value.setAttribute('aria-valuenow',String(parts[name]));
    }
    clock.setAttribute('aria-label',
      `${parts.days} days, ${parts.hours} hours, ${parts.minutes} minutes, ${parts.seconds} seconds`);
  }

  function showConfigured(ms){
    showParts(partsFromSeconds(Math.floor(ms/1000)));
  }

  function showRemaining(ms){
    showParts(partsFromSeconds(Math.ceil(ms/1000)));
  }

  function showError(text){
    error.textContent=text;
    error.hidden=!text;
  }

  function ensureAudio(){
    try{
      if(!audioContext)audioContext=new (window.AudioContext||window.webkitAudioContext)();
      if(audioContext.state==='suspended')audioContext.resume();
    }catch(e){
      console.warn('Timer audio unavailable',e);
    }
  }

  function playTimerSound(){
    ensureAudio();
    if(!audioContext)return;
    try{
      const now=audioContext.currentTime;
      for(const offset of [0,0.22,0.44]){
        const oscillator=audioContext.createOscillator();
        const gain=audioContext.createGain();
        oscillator.type='sine';
        oscillator.frequency.setValueAtTime(880,now+offset);
        gain.gain.setValueAtTime(.0001,now+offset);
        gain.gain.exponentialRampToValueAtTime(.25,now+offset+.015);
        gain.gain.exponentialRampToValueAtTime(.0001,now+offset+.14);
        oscillator.connect(gain).connect(audioContext.destination);
        oscillator.start(now+offset);
        oscillator.stop(now+offset+.16);
      }
    }catch(e){
      console.warn('Timer audio could not play',e);
    }
  }

  function syncNative(){
    const bridge=window.SevenDaysApp;
    if(!bridge?.syncCustomTimer)return;
    const running=state?.phase==='running'&&Number.isSafeInteger(state.deadline);
    bridge.syncCustomTimer(
      state?.phase||'idle',
      running?String(state.deadline):'',
      running?String(state.rare===true):''
    );
  }

  function refresh(){
    clearTimeout(tick);
    if(state?.phase!=='running')return;
    const remaining=Math.max(0,Math.min(maxMs,state.deadline-Date.now()));
    if(remaining===0){
      complete();
      return;
    }
    showRemaining(remaining);
    tick=setTimeout(refresh,remaining%1000||1000);
  }

  function render(){
    clearTimeout(tick);
    if(!state)return;
    const phase=state.phase;
    const finished=phase==='finished';
    const editable=phase==='idle';
    clock.hidden=finished;
    ending.hidden=!finished;
    if(finished)ending.textContent=state.rare?'You Died':'You Survived';
    for(const field of Object.values(fields)){
      field.up.disabled=!editable;
      field.down.disabled=!editable;
    }
    startButton.hidden=phase!=='idle';
    pauseButton.hidden=phase!=='running';
    resumeButton.hidden=phase!=='paused';
    stopButton.hidden=phase!=='running'&&phase!=='paused';
    resetButton.hidden=finished;
    repeatButton.hidden=!finished;
    newButton.hidden=!finished;
    if(phase==='idle')showConfigured(state.durationMs);
    else if(phase==='paused')showRemaining(state.remainingMs);
    else if(phase==='running')refresh();
  }

  function begin(){
    if(!state)return;
    if(state.durationMs<=0){
      showError('Set a time first.');
      return;
    }
    ensureAudio();
    clearTimeout(tick);
    const next={
      phase:'running',durationMs:state.durationMs,deadline:Date.now()+state.durationMs,
      remainingMs:0,rare:Math.random()<1/1000
    };
    if(!save(next)){
      showError('Could not save the timer. Tap to retry.');
      return;
    }
    state=next;
    showError('');
    syncNative();
    window.SevenDaysApp?.requestTimerNotifications?.();
    render();
  }

  function complete(){
    clearTimeout(tick);
    if(!state||state.phase!=='running')return;
    const finished={...state,phase:'finished',remainingMs:0};
    const saved=save(finished);
    state=finished;
    let handled=false;
    try{
      handled=window.SevenDaysApp?.completeCustomTimer?.(
        String(finished.deadline||0),finished.rare===true
      )===true;
    }catch(e){
      console.warn('Timer completion notification unavailable',e);
    }
    render();
    showError(saved?'':'Could not save the timer result.');
    if(!handled)playTimerSound();
  }

  function pause(){
    if(state?.phase!=='running')return;
    const remaining=Math.max(0,state.deadline-Date.now());
    if(remaining===0){
      complete();
      return;
    }
    clearTimeout(tick);
    const next={...state,phase:'paused',deadline:null,remainingMs:remaining};
    state=next;
    showError(save(next)?'':'Could not save the timer.');
    syncNative();
    render();
  }

  function resume(){
    if(state?.phase!=='paused'||state.remainingMs<=0)return;
    ensureAudio();
    clearTimeout(tick);
    const next={...state,phase:'running',deadline:Date.now()+state.remainingMs,remainingMs:0};
    if(!save(next)){
      showError('Could not save the timer. Tap to retry.');
      return;
    }
    state=next;
    showError('');
    syncNative();
    render();
  }

  function stop(){
    if(!state||!['running','paused'].includes(state.phase))return;
    clearTimeout(tick);
    const next=idleState(state.durationMs);
    state=next;
    showError(save(next)?'':'Could not save the timer.');
    syncNative();
    render();
  }

  function reset(){
    clearTimeout(tick);
    const next=idleState(0);
    state=next;
    showError(save(next)?'':'Could not save the timer.');
    syncNative();
    render();
  }

  function adjust(unit,delta){
    if(state?.phase!=='idle')return;
    const parts=partsFromSeconds(Math.round(state.durationMs/1000));
    const value=parts[unit]+delta;
    if(value<0||value>fields[unit].max)return;
    parts[unit]=value;
    const next=idleState((((parts.days*24+parts.hours)*60+parts.minutes)*60+parts.seconds)*1000);
    state=next;
    showError(save(next)?'':'Could not save the timer.');
    render();
  }

  function newDuration(){
    if(state?.phase!=='finished')return;
    clearTimeout(tick);
    const next=idleState(state.durationMs);
    state=next;
    showError(save(next)?'':'Could not save the timer.');
    syncNative();
    render();
  }

  function open(){
    const existing=read();
    state=existing||idleState(0);
    if(!existing)save(state);
    stage.hidden=false;
    showError('');
    render();
  }

  function close(){
    clearTimeout(tick);
    stage.hidden=true;
  }

  for(const [unit,field] of Object.entries(fields)){
    field.up.addEventListener('click',()=>adjust(unit,1));
    field.down.addEventListener('click',()=>adjust(unit,-1));
    field.value.addEventListener('keydown',event=>{
      if(event.key==='ArrowUp'){event.preventDefault();adjust(unit,1);}
      else if(event.key==='ArrowDown'){event.preventDefault();adjust(unit,-1);}
    });
  }
  startButton.addEventListener('click',begin);
  pauseButton.addEventListener('click',pause);
  resumeButton.addEventListener('click',resume);
  stopButton.addEventListener('click',stop);
  resetButton.addEventListener('click',reset);
  repeatButton.addEventListener('click',begin);
  newButton.addEventListener('click',newDuration);
  menuButton.addEventListener('click',()=>{
    close();
    onExit?.();
  });
  document.addEventListener('visibilitychange',()=>{
    if(document.visibilityState==='visible')refresh();
  });
  window.addEventListener('pageshow',refresh);

  return {open,close,refresh};
}

function createSevenDaysCountdown(){
  const storageKey='sevendays.countdown.v1';
  const weekMs=7*24*60*60*1000;
  const stage=document.getElementById('countdownStage');
  const clock=document.getElementById('countdownClock');
  const start=document.getElementById('countdownStart');
  const error=document.getElementById('countdownError');
  const alerts=document.getElementById('enableCountdownAlerts');
  const ending=document.getElementById('countdownEnding');
  const postGameMenu=document.getElementById('postGameMenu');
  const playAgain=document.getElementById('playAgain');
  const customTimerButton=document.getElementById('customTimerOpen');
  const postGameState=readSevenDaysPostGame();
  let unlocked=postGameState.unlocked;
  let postGameView=postGameState.view;
  let state=null;
  let timer;

  function read(){
    try{
      const value=JSON.parse(localStorage.getItem(storageKey));
      if(value&&value.phase==='ready')return {phase:'ready'};
      if(value&&value.phase==='gifted'&&Number.isSafeInteger(value.deadline))return value;
      if(value&&(value.phase==='running'||value.phase==='finished')&&
        Number.isSafeInteger(value.deadline)&&typeof value.rare==='boolean')return value;
    }catch(e){
      console.warn('Countdown state unavailable',e);
    }
    return null;
  }

  function save(value){
    try{
      localStorage.setItem(storageKey,JSON.stringify(value));
      return true;
    }catch(e){
      console.warn('Countdown state could not be saved',e);
      return false;
    }
  }

  function setPostGameView(view){
    postGameView=view;
    writeSevenDaysPostGame({unlocked,view:postGameView});
  }

  function unlockPostGame(){
    if(unlocked)return;
    unlocked=true;
    writeSevenDaysPostGame({unlocked,view:postGameView});
  }

  function showTime(ms){
    const seconds=Math.ceil(ms/1000);
    const parts=[Math.floor(seconds/86400),Math.floor(seconds/3600)%24,Math.floor(seconds/60)%60,seconds%60];
    const text=parts.map(value=>String(value).padStart(2,'0')).join(':');
    if(clock.textContent!==text||!clock.hasAttribute('aria-label')){
      clock.textContent=text;
      clock.setAttribute('aria-label',parts.map((value,index)=>value+' '+['days','hours','minutes','seconds'][index]).join(', '));
    }
  }

  function refresh(){
    clearTimeout(timer);
    if(state?.phase!=='running')return;
    const remaining=Math.max(0,Math.min(weekMs,state.deadline-Date.now()));
    if(remaining===0){
      state={...state,phase:'finished'};
      unlockPostGame();
      save(state);
      render();
      return;
    }
    showTime(remaining);
    timer=setTimeout(refresh,remaining%1000||1000);
  }

  function refreshAlertButton(){
    const bridge=window.SevenDaysApp;
    alerts.hidden=state?.phase!=='running'||state.deadline<=Date.now()||
      !bridge?.enableCountdownAlerts||bridge.countdownAlertsEnabled();
  }

  alerts.addEventListener('click',()=>window.SevenDaysApp?.enableCountdownAlerts?.());
  window.addEventListener('sevendays-notification-permission',refreshAlertButton);

  function render(){
    if(!state)return;
    window.SevenDaysApp?.syncCountdownAlerts?.(String(state.phase==='running'?state.deadline:0));
    refreshAlertButton();
    const gifted=state.phase==='gifted';
    const finished=state.phase==='finished'||gifted;
    if(finished)unlockPostGame();
    stage.hidden=false;
    start.hidden=state.phase!=='ready';
    document.getElementById('countdownStop').hidden=state.phase!=='running';
    clock.hidden=finished;
    ending.hidden=!finished;
    postGameMenu.hidden=!finished||!unlocked;
    if(finished){
      ending.textContent=gifted?'Curse passed':state.rare?'You Died':'You Survived';
    }else if(state.phase==='ready'){
      showTime(weekMs);
    }else{
      refresh();
    }
  }

  const customTimer=createSevenDaysCustomTimer(()=>{
    setPostGameView('game');
    stage.hidden=false;
    render();
  });

  start.addEventListener('click',()=>{
    if(state?.phase!=='ready')return;
    const running={phase:'running',deadline:Date.now()+weekMs,rare:Math.random()<1/1000};
    if(!save(running)){
      error.textContent='Could not save the countdown. Tap to retry.';
      error.hidden=false;
      return;
    }
    state=running;
    error.hidden=true;
    render();
  });

  customTimerButton.addEventListener('click',()=>{
    if(!unlocked||!state?.phase||!['finished','gifted'].includes(state.phase))return;
    stage.hidden=true;
    setPostGameView('timer');
    customTimer.open();
  });

  playAgain.addEventListener('click',()=>{
    if(!unlocked||!['finished','gifted'].includes(state?.phase))return;
    clearTimeout(timer);
    let removed=false;
    try{
      localStorage.removeItem(storageKey);
      removed=localStorage.getItem(storageKey)===null;
    }catch(e){
      console.warn('Countdown state could not be reset',e);
    }
    if(!removed){
      error.textContent='Could not reset the countdown. Tap to retry.';
      error.hidden=false;
      return;
    }
    window.SevenDaysGift?.reset?.();
    window.SevenDaysApp?.syncCountdownAlerts?.('0');
    setPostGameView('game');
    location.reload();
  });

  document.addEventListener('visibilitychange',()=>{
    if(document.visibilityState==='visible')refresh();
  });
  window.addEventListener('pageshow',refresh);

  return {
    giftDeadline(){return state?.phase==='running'?state.deadline:null;},
    acceptGift(deadline,paidAt){
      if(state?.deadline!==deadline||!['running','finished'].includes(state.phase)||
        !Number.isSafeInteger(paidAt)||paidAt>=deadline)return false;
      const gifted={...state,phase:'gifted'};
      if(!save(gifted))return false;
      clearTimeout(timer);
      state=gifted;
      unlockPostGame();
      error.hidden=true;
      render();
      return true;
    },
    reveal(){
      if(state)return;
      state={phase:'ready'};
      save(state);
      render();
    },
    resume(){
      const savedPostGame=readSevenDaysPostGame();
      unlocked=savedPostGame.unlocked;
      postGameView=savedPostGame.view;
      state=read();
      if(unlocked&&postGameView==='timer'){
        stage.hidden=true;
        customTimer.open();
        return true;
      }
      if(!state)return false;
      render();
      return true;
    }
  };
}

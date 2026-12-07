/* The clock uses a stored deadline, never a count of rendered ticks. */
function createSevenDaysCountdown(){
  const storageKey='sevendays.countdown.v1';
  const weekMs=7*24*60*60*1000;
  const stage=document.getElementById('countdownStage');
  const clock=document.getElementById('countdownClock');
  const start=document.getElementById('countdownStart');
  const error=document.getElementById('countdownError');
  const alerts=document.getElementById('enableCountdownAlerts');
  const ending=document.getElementById('countdownEnding');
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
    window.SevenDaysApp?.syncCountdownAlerts?.(String(state.phase==='running'?state.deadline:0));
    refreshAlertButton();
    const gifted=state.phase==='gifted';
    const finished=state.phase==='finished'||gifted;
    stage.hidden=false;
    start.hidden=state.phase!=='ready';
    document.getElementById('countdownStop').hidden=state.phase!=='running';
    clock.hidden=finished;
    ending.hidden=!finished;
    if(finished){
      ending.textContent=gifted?'Curse passed':state.rare?'You Died':'You Survived';
    }else if(state.phase==='ready'){
      showTime(weekMs);
    }else{
      refresh();
    }
  }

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
      state=read();
      if(!state)return false;
      render();
      return true;
    }
  };
}

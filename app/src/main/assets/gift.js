/* The APK can stop a clock only after the configured gift server confirms capture. */
function createSevenDaysGift(countdown){
  const button=document.getElementById('countdownStop');
  const testButton=document.getElementById('sendTestGift');
  const bridge=window.SevenDaysApp;
  if(bridge?.selfTextAvailable?.()===true){
    testButton.hidden=false;
    testButton.addEventListener('click',()=>bridge.openSelfTextTest());
  }
  const message=document.getElementById('countdownError');
  const storageKey='sevendays.gift.v1';
  const origin=window.SevenDaysApp?.giftOrigin?.()||'';
  let checking=false,retryTimer,generation=0;

  function status(text){
    message.textContent=text;
    message.hidden=!text;
  }

  function read(){
    try{return JSON.parse(localStorage.getItem(storageKey));}catch{return null;}
  }

  async function refresh(){
    const pending=read();
    const current=generation;
    if(!origin||!pending?.token||checking)return;
    checking=true;
    try{
      const response=await fetch(origin+'/api/status',{
        headers:{Authorization:'Bearer '+pending.token},cache:'no-store',
      });
      if(!response.ok||current!==generation)return;
      const result=await response.json();
      if(current!==generation)return;
      if(result.state==='paid'&&countdown.acceptGift(pending.deadline,result.paidAt)){
        localStorage.removeItem(storageKey);
        return true;
      }
    }catch{
      // A temporary offline state never stops the countdown.
    }finally{
      if(current===generation)checking=false;
    }
  }

  button.addEventListener('click',()=>{
    const deadline=countdown.giftDeadline();
    if(!deadline)return;
    if(!origin){
      status('Gift checkout isn’t connected on this build.');
      return;
    }
    let pending=read();
    if(!pending||pending.deadline!==deadline){
      const token=Array.from(crypto.getRandomValues(new Uint8Array(32)),
        b=>b.toString(16).padStart(2,'0')).join('');
      pending={token,deadline};
      try{localStorage.setItem(storageKey,JSON.stringify(pending));}
      catch{status('Couldn’t save the checkout. Try again.');return;}
    }
    status('');
    window.SevenDaysApp.openGiftCheckout(pending.token,String(deadline));
  });

  function checkOnReturn(){
    clearTimeout(retryTimer);
    if(!origin||!read())return;
    let attempts=0;
    async function check(){
      if(await refresh()||!read()||++attempts>=5)return;
      retryTimer=setTimeout(check,1500);
    }
    check();
  }

  document.addEventListener('visibilitychange',()=>{
    if(document.visibilityState==='visible')checkOnReturn();
    else clearTimeout(retryTimer);
  });
  window.addEventListener('pageshow',checkOnReturn);
  function reset(){
    generation++;
    checking=false;
    clearTimeout(retryTimer);
    try{localStorage.removeItem(storageKey);}catch{}
  }
  return {refresh:checkOnReturn,reset,browserUnavailable:()=>status('Couldn’t open the checkout in your browser.')};
}

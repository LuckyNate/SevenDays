/* STOP shares the Seven Days download link. Returning to the app ends the countdown. */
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
  const shareText='Your friend gifted you Seven Days — the app that tells you exactly how much time you have left: '+
    'https://github.com/LuckyNate/SevenDays/releases/latest/download/SevenDays.apk';
  let checking=false;

  function status(text){
    message.textContent=text;
    message.hidden=!text;
  }

  function read(){
    try{return JSON.parse(localStorage.getItem(storageKey));}catch{return null;}
  }

  function clear(){
    try{localStorage.removeItem(storageKey);}catch{}
  }

  function refresh(){
    if(checking)return false;
    const pending=read();
    if(!pending||typeof pending.deadline!=='number')return false;
    checking=true;
    try{
      return countdown.acceptGift(pending.deadline,Date.now());
    }finally{
      clear();
      checking=false;
    }
  }

  button.addEventListener('click',async()=>{
    const deadline=countdown.giftDeadline();
    if(!deadline)return;
    try{
      localStorage.setItem(storageKey,JSON.stringify({deadline}));
    }catch{
      status('Couldn’t save the gift. Try again.');
      return;
    }
    status('');
    if(bridge?.shareGiftLink){
      bridge.shareGiftLink(shareText);
      return;
    }
    if(navigator.share){
      try{
        await navigator.share({title:'Seven Days',text:shareText});
      }catch(error){
        if(error?.name==='AbortError')clear();
        return;
      }
    }else{
      try{await navigator.clipboard?.writeText(shareText);}catch{}
    }
    refresh();
  });

  function reset(){
    checking=false;
    clear();
  }

  function shareUnavailable(){
    clear();
    status('Couldn’t open sharing. Try again.');
  }

  document.addEventListener('visibilitychange',()=>{
    if(document.visibilityState==='visible')refresh();
  });
  window.addEventListener('pageshow',refresh);
  return {refresh,reset,shareUnavailable};
}

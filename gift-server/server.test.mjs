import assert from 'node:assert/strict';
import {test} from 'node:test';
import {once} from 'node:events';
import {giftServer} from './server.mjs';

test('approval does not charge; Send capture enables a single recipient claim',async t=>{
  let now=Date.parse('2026-12-06T17:20:00Z'),next=0;
  const orders=new Map();
  const captures=[];
  const createKeys=[];
  const origin='https://prankdom.example';
  const server=giftServer({origin,clientId:'test-only',dbPath:':memory:',now:()=>now,
    async paypal(verb,path,{body,requestId}={}){
      if(path==='/v2/checkout/orders'){
        assert.equal(verb,'POST');
        assert.equal(body.intent,'CAPTURE');
        assert.deepEqual(body.purchase_units[0].amount,{value:'0.99',currency_code:'USD'});
        createKeys.push(requestId);
        const id='TESTORDER'+(++next);
        orders.set(id,{id,status:'CREATED',purchase_units:body.purchase_units});
        return {id};
      }
      const id=path.split('/')[4];
      const order=orders.get(id);
      assert(order);
      if(verb==='POST'){
        assert(path.endsWith('/capture'));
        assert.equal(order.status,'APPROVED');
        captures.push(requestId);
        order.status='COMPLETED';
        order.purchase_units[0].payments={captures:[{
          status:'COMPLETED',amount:{value:'0.99',currency_code:'USD'},create_time:new Date(now).toISOString(),
        }]};
        // Real capture representations need not repeat the order's amount/custom_id.
        return {id,status:order.status,purchase_units:[{payments:order.purchase_units[0].payments}]};
      }
      return order;
    },
  });
  server.listen(0,'127.0.0.1'); await once(server,'listening');
  t.after(()=>new Promise(resolve=>server.close(resolve)));
  const base='http://127.0.0.1:'+server.address().port;
  const buyer='a'.repeat(64),wrongBuyer='b'.repeat(64);
  const api=(path,value,token=buyer)=>fetch(base+'/api/'+path,{headers:{
    authorization:'Bearer '+token,'content-type':'application/json',origin:'https://appassets.androidplatform.net',
  },...(value===undefined?{}:{method:'POST',body:JSON.stringify(value)})});
  const gift={channel:'sms',address:'+1 (555) 010-2026',deadline:now+60000};
  assert.equal((await api('capture',{})).status,409);
  const orderRes=await api('order',gift);
  assert.equal(orderRes.headers.get('access-control-allow-origin'),'https://appassets.androidplatform.net');
  const {orderId}=await orderRes.json();
  assert.equal((await api('order',{...gift,address:'+1 (555) 010-2027'})).status,409);
  assert.equal((await api('approve',{orderId},wrongBuyer)).status,404);
  assert.equal((await api('approve',{orderId})).status,409);
  assert.equal((await api('capture',{})).status,409);
  orders.get(orderId).status='APPROVED';
  const approved=await (await api('approve',{orderId})).json();
  assert.equal(approved.state,'approved');
  assert.equal(approved.paidAt,null);
  assert.equal(captures.length,0);
  const giftUrl=base+new URL(approved.link).pathname;
  assert.match(await (await fetch(giftUrl)).text(),/isn’t ready yet/);
  assert.match(await (await fetch(giftUrl,{method:'POST'})).text(),/isn’t ready yet/);
  const paid=await (await api('capture',{})).json();
  assert.equal(paid.state,'paid');
  assert.equal(paid.paidAt,now);
  assert.equal((await (await api('status')).json()).state,'paid');
  assert.equal((await (await api('capture',{})).json()).state,'paid');
  assert.equal(captures.length,1);
  assert.equal(createKeys.length,1);
  assert.match(await (await fetch(giftUrl)).text(),/Redeem your gift/);
  assert.match(await (await fetch(giftUrl,{method:'POST'})).text(),/Gift redeemed/);
  assert.match(await (await fetch(giftUrl,{method:'POST'})).text(),/already been redeemed/);

  const newBuyer='c'.repeat(64);
  const second=await (await api('order',{...gift,channel:'email',address:'friend@example.com'},newBuyer)).json();
  orders.get(second.orderId).status='APPROVED';
  assert.equal((await api('approve',second,newBuyer)).status,200);
  now=gift.deadline;
  assert.equal((await api('capture',{},newBuyer)).status,409);
  assert.equal(captures.length,1);
});

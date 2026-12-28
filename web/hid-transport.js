/* X11 Araújo Web — read-only WebHID transport.
 * Never sends configuration reports. Reads only after passive 03 55 model event.
 */
(() => {
  "use strict";
  const VID = 0x1D57;
  const RECEIVER_PID = 0xFA60;
  const REPORT_LENGTHS = {0x04:56, 0x05:15, 0x06:9, 0x0B:8, 0xA0:8};
  const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

  function collectionsFor(device) {
    return (device.collections || []).filter(c => c.usagePage === 0x0B);
  }
  function hasFeature(collections, id) {
    return collections.some(c => (c.featureReports || []).some(r => r.reportId === id));
  }
  function hasInput(collections, id) {
    return collections.some(c => (c.inputReports || []).some(r => r.reportId === id));
  }
  function checkDevice(device) {
    if (device.vendorId !== VID || device.productId !== RECEIVER_PID) {
      throw new Error("A leitura de configuração está limitada ao receptor 2.4 GHz 1D57:FA60.");
    }
    const cs = collectionsFor(device);
    if (!cs.length || !hasInput(cs, 0x03) ||
        ![0x04,0x05,0x06,0x0B,0xA0].every(id => hasFeature(cs,id))) {
      throw new Error("Descritores HID não expõem todos os relatórios esperados na coleção de configuração. Nenhuma leitura foi tentada.");
    }
    return cs;
  }
  async function waitForPassiveIdentity(device, timeoutMs=12000) {
    return new Promise(resolve => {
      let done = false;
      const finish = ok => {
        if (done) return;
        done = true;
        clearTimeout(timer);
        device.removeEventListener("inputreport", onInput);
        resolve(ok);
      };
      const onInput = event => {
        if (event.reportId === 0x03 && event.data.byteLength >= 1 &&
            event.data.getUint8(0) === 0x55) finish(true);
      };
      const timer = setTimeout(() => finish(false), timeoutMs);
      device.addEventListener("inputreport", onInput);
    });
  }
  async function readFeature(device, targetId) {
    const total = REPORT_LENGTHS[targetId];
    if (!total) throw new Error("Relatório não permitido.");
    const request = Uint8Array.from([targetId,total,0,1,0,0,0]);
    let handshake = null;
    let lastError = null;
    for (let attempt=0; attempt<5; attempt++) {
      try {
        await device.sendFeatureReport(0xA0, request);
        await sleep(500);
        const candidate = await device.receiveFeatureReport(0xA0);
        if (candidate.byteLength >= 7 && candidate.getUint8(0) === 0x01) {
          handshake = candidate;
          break;
        }
        lastError = new Error("Handshake sem confirmação na tentativa " + (attempt+1) + "/5.");
      } catch (error) { lastError = error; }
      await sleep(200);
    }
    if (!handshake) throw new Error("Handshake 0xA0 não confirmou o relatório 0x" +
      targetId.toString(16).toUpperCase() + (lastError ? ": " + lastError.message : ""));
    const data = await device.receiveFeatureReport(targetId);
    if (data.byteLength !== total - 1) {
      throw new Error("Leitura 0x" + targetId.toString(16).toUpperCase() +
        " retornou " + (data.byteLength + 1) + " bytes; esperado " + total + ".");
    }
    const report = new Uint8Array(total);
    report[0] = targetId;
    report.set(new Uint8Array(data.buffer, data.byteOffset, data.byteLength),1);
    if (report[1] !== total || report[2] !== 0x01) {
      throw new Error("Cabeçalho inválido no relatório 0x" + targetId.toString(16).toUpperCase());
    }
    return report;
  }
  function publishBattery(event) {
    const data = event.data;
    if (event.reportId !== 0x03 || data.byteLength < 4) return;
    const bytes = new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
    if (bytes[0] !== 0x55 || (bytes[1] !== 0x40 && bytes[1] !== 0x41)) return;
    const state = bytes[2], reportedPercent = bytes[3];
    if (![1,2,3].includes(state) || reportedPercent > 100) return;
    const percent = state === 2 ? 100 : reportedPercent;
    window.dispatchEvent(new CustomEvent("x11battery", {detail:{percent,charging:state===3}}));
  }
  async function inspect(device) {
    checkDevice(device);
    if (!device.opened) await device.open();
    device.addEventListener("inputreport", publishBattery);
    const identified = await waitForPassiveIdentity(device);
    if (!identified) {
      return {identified:false, message:"Nenhum evento passivo 03 55 recebido. Mova ou acorde o mouse e tente novamente. Nenhum relatório de configuração foi consultado."};
    }
    const results = {};
    const errors = [];
    for (const id of [0x0B,0x06,0x05,0x04]) {
      try { results[id] = await readFeature(device,id); }
      catch (e) { errors.push("0x"+id.toString(16).toUpperCase()+": "+e.message); }
    }
    return {identified:true, reports:results, errors};
  }
  window.X11HidTransport = Object.freeze({checkDevice, inspect});
})();

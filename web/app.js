const connection = document.querySelector("#connection");
const previewStatus = document.querySelector("#previewStatus");
const browserMessage = document.querySelector("#browserMessage");
const connectButton = document.querySelector("#connect");
const notice = document.querySelector("#browserNotice");
const batteryValue = document.querySelector("#batteryValue");
const batteryStatus = document.querySelector("#batteryStatus");
const batteryState = document.querySelector("#batteryState");
const batteryFill = document.querySelector("#batteryFill");
window.addEventListener("x11battery", ({detail}) => {
  batteryValue.textContent = detail.percent + "%";
  batteryStatus.textContent = detail.charging ? "O mouse está carregando." : "Nível informado pelo receptor 2.4 GHz.";
  batteryState.textContent = detail.charging ? "CARREGANDO" : "DESCARREGANDO";
  batteryFill.style.width = detail.percent + "%";
  batteryFill.style.background = detail.percent <= 20 ? "#ff7373" : detail.percent <= 50 ? "#e7bd65" : "#55e6a5";
  batteryFill.parentElement.setAttribute("aria-label", "Bateria " + detail.percent + " por cento");
});

const VID = 0x1D57;
const DEVICES = [
  { productId: 0xFA60, label: "receptor 2.4 GHz" },
  { productId: 0xFA55, label: "conexão USB com fio" }
];

const dpiDefaults = [800, 1600, 2400, 3200, 5000, 22000];
let activeStage = 2;
function runProtocolSelfTests() {
  const p = window.X11Protocol;
  const dpi = p.buildDpiReport([800,1600,2400,3200,5000,22000],2,false,true,stageColors);
  const polling = p.buildPollingReport(1000);
  const light = p.buildLightingReport();
  const buttons = p.buildButtonMapReport(["left","right","middle","back","forward"]);
  const checks = [
    p.validateReport(dpi,0x04,56),
    p.validateReport(polling,0x06,9),
    p.validateReport(light,0x05,15),
    p.validateButtonMapReport(buttons),
    JSON.stringify(p.decodeDpiReport(dpi)?.stages) === JSON.stringify([800,1600,2400,3200,5000,22000]),
    p.decodePollingReport(polling) === 1000,
    p.decodeLightingReport(light)?.mode === 0,
    dpi[5] === 0x3F,
    dpi[24] === 2,
    dpi[49] === 0x02,
    polling[3] === 0x01 && polling[4] === 0xFE
  ];
  if (checks.some(value => !value)) throw new Error("Falha nos testes internos do protocolo HID.");
  return checks.length;
}

const stageColors = [[255,0,0],[0,255,0],[0,0,255],[255,255,0],[0,255,255],[255,0,255]];
try { runProtocolSelfTests(); } catch (error) { browserMessage.textContent = error.message; notice.classList.add("warning"); connectButton.disabled = true; }
const stages = document.querySelector("#dpiStages");
dpiDefaults.forEach((dpi, index) => {
  const item = document.createElement("div");
  item.className = "stage";
  const label = document.createElement("label");
  label.textContent = `ESTÁGIO 0${index + 1}`;
  const input = document.createElement("input");
  input.type = "number";
  input.min = "50";
  input.max = "22000";
  input.step = "any";
  input.value = String(dpi);
  input.setAttribute("aria-label", `DPI do estágio ${index + 1}`);
  input.addEventListener("change", () => {
    const value = Number(input.value);
    const validIncrement = value <= 10000 ? value % 50 === 0 : value % 100 === 0;
    if (!Number.isInteger(value) || value < 50 || value > 22000 || !validIncrement) {
      input.setCustomValidity("Use intervalos de 50 DPI até 10.000 e de 100 DPI acima disso.");
      input.reportValidity();
      return;
    }
    input.setCustomValidity("");
    showPreviewOnly("DPI");
  });
  item.append(label, input);
  stages.append(item);
});

function showPreviewOnly(setting) {
  try {
    const dpiValues = [...stages.querySelectorAll("input")].map(input => Number(input.value));
    const dpiReport = window.X11Protocol.buildDpiReport(dpiValues, activeStage, document.querySelector("#angleSnap").checked, document.querySelector("#rippleControl").checked, stageColors);
    const pollingButton = document.querySelector("#polling .selected");
    const pollingHz = Number(pollingButton?.textContent.replace(" Hz", "")) || 1000;
    const pollingReport = window.X11Protocol.buildPollingReport(pollingHz);
    const color = document.querySelector("#lightColor").value;
    const rgb = [1,3,5].map(i => parseInt(color.slice(i, i+2), 16));
    const debounce = Number(document.querySelector("#debounce").value);
    const lightingReport = window.X11Protocol.buildLightingReport({
      mode:Number(document.querySelector("#lightMode").value),
      speed:Number(document.querySelector("#lightSpeed").value),
      brightness:Number(document.querySelector("#lightBrightness").value),
      red:rgb[0],green:rgb[1],blue:rgb[2],debounce,
      sleepMinutes:Number(document.querySelector("#sleepMinutes").value),
      deepSleepMinutes:Number(document.querySelector("#deepSleepMinutes").value)
    });
    const buttonActions = [...document.querySelectorAll(".button-action")].map(select => select.value);
    const buttonReport = window.X11Protocol.buildButtonMapReport(buttonActions);
    const dpiDecodedPreview = window.X11Protocol.decodeDpiReport(dpiReport);
    const dpiQuantized = dpiDecodedPreview && dpiDecodedPreview.stages.some((value, index) => value !== dpiValues[index]);
    const valid = window.X11Protocol.validateReport(dpiReport,0x04,56) &&
      window.X11Protocol.validateReport(pollingReport,0x06,9) &&
      window.X11Protocol.validateReport(lightingReport,0x05,15) &&
      window.X11Protocol.validateButtonMapReport(buttonReport);
    previewStatus.textContent = valid
      ? `${setting}: prévia local montada e checksum validado. ${dpiQuantized ? "Atenção: alguns DPI são arredondados pela codificação do protocolo; confira os valores efetivamente representados. " : ""}Isto não representa uma leitura do mouse; nada foi enviado.`
      : "Falha na validação local da prévia. Nada foi enviado ao mouse.";
  } catch (error) {
    previewStatus.textContent = `Prévia não validada: ${error.message}. Nada foi enviado ao mouse.`;
  }
}

document.querySelector("#polling").addEventListener("click", (event) => {
  const button = event.target.closest("button");
  if (!button) return;
  document.querySelectorAll("#polling button").forEach((item) => item.classList.remove("selected"));
  button.classList.add("selected");
  showPreviewOnly("Polling rate");
});

document.querySelector("#lightColor").addEventListener("input", () => showPreviewOnly("Iluminação"));
["#lightMode", "#lightBrightness", "#lightSpeed", "#sleepMinutes", "#deepSleepMinutes"].forEach(selector => document.querySelector(selector).addEventListener("change", () => showPreviewOnly("Iluminação")));
document.querySelectorAll(".button-action").forEach(select => select.addEventListener("change", () => showPreviewOnly("Mapeamento dos botões")));
document.querySelector("#activeStage").addEventListener("change", event => { activeStage = Number(event.target.value); showPreviewOnly("Estágio ativo"); });
["#angleSnap", "#rippleControl"].forEach(selector => document.querySelector(selector).addEventListener("change", () => showPreviewOnly("Sensor")));
document.querySelector("#debounce").addEventListener("change", () => showPreviewOnly("Debounce"));

const secure = window.isSecureContext;
const supportsWebHid = "hid" in navigator;
const isAndroid = /Android/i.test(navigator.userAgent);

if (!secure) {
  browserMessage.textContent = "Abra o site por HTTPS. APIs de hardware exigem um contexto seguro.";
} else if (!supportsWebHid && isAndroid) {
  browserMessage.textContent = "Este Android/navegador não disponibiliza WebHID. A página pode abrir, mas o navegador não oferece o canal HID necessário para controlar o mouse. Nenhuma instalação alternativa é presumida.";
  notice.classList.add("warning");
} else if (!supportsWebHid) {
  browserMessage.textContent = "WebHID não está disponível. Use um navegador Chromium compatível em computador.";
  notice.classList.add("warning");
} else {
  browserMessage.textContent = "WebHID está disponível. A próxima etapa é uma leitura passiva do receptor; nenhuma configuração será gravada nesta versão.";
}

function describeCollections(device) {
  return (device.collections || []).map((collection, index) => {
    const inputIds = (collection.inputReports || []).map((report) => report.reportId);
    const outputIds = (collection.outputReports || []).map((report) => report.reportId);
    const featureIds = (collection.featureReports || []).map((report) => report.reportId);
    return `Coleção ${index + 1}: uso ${collection.usagePage}/${collection.usage}; input [${inputIds.join(", ")}]; output [${outputIds.join(", ")}]; feature [${featureIds.join(", ")}]`;
  }).join(" | ");
}

function applyReadbackToControls({dpi, polling, lighting}) {
  if (dpi) {
    [...stages.querySelectorAll("input")].forEach((input, index) => {
      input.value = String(dpi.stages[index] ?? input.value);
    });
    activeStage = dpi.activeStage;
    if (Array.isArray(dpi.colors) && dpi.colors.length === 6) {
      dpi.colors.forEach((color, index) => {
        if (Array.isArray(color) && color.length === 3) stageColors[index] = [...color];
      });
    }
    document.querySelector("#activeStage").value = String(dpi.activeStage);
    document.querySelector("#angleSnap").checked = dpi.angleSnap;
    document.querySelector("#rippleControl").checked = dpi.rippleControl;
  }
  if (polling) {
    document.querySelectorAll("#polling button").forEach(button => {
      button.classList.toggle("selected", Number(button.textContent.replace(" Hz", "")) === polling);
    });
  }
  if (lighting) {
    document.querySelector("#lightMode").value = String(lighting.mode);
    document.querySelector("#lightSpeed").value = String(lighting.speed);
    document.querySelector("#lightBrightness").value = String(lighting.brightness);
    document.querySelector("#lightColor").value = "#" + [lighting.red, lighting.green, lighting.blue]
      .map(value => value.toString(16).padStart(2, "0")).join("");
    document.querySelector("#sleepMinutes").value = String(lighting.sleepMinutes);
    document.querySelector("#deepSleepMinutes").value = String(lighting.deepSleepMinutes);
    document.querySelector("#debounce").value = String(lighting.debounce);
  }
  const loaded = [dpi && "DPI", polling && "polling", lighting && "iluminação"].filter(Boolean);
  previewStatus.textContent = loaded.length
    ? "Leitura validada do receptor: " + loaded.join(", ") + ". Os controles acima refletem somente os relatórios que passaram na validação; gravação continua desativada."
    : "O modelo foi identificado, mas nenhum relatório de configuração passou na validação. Os controles continuam sendo apenas prévias locais.";
}

connectButton.addEventListener("click", async () => {
  if (!secure || !supportsWebHid) {
    connection.textContent = !secure
      ? "Conexão indisponível: abra a página por HTTPS."
      : "WebHID não está disponível neste navegador. Nenhum acesso ao hardware foi tentado.";
    return;
  }
  connectButton.disabled = true;
  try {
    const devices = await navigator.hid.requestDevice({filters:[{vendorId:VID,productId:0xFA60}]});
    if (!devices.length) { connection.textContent = "Nenhum receptor foi selecionado."; return; }
    const device = devices[0];
    connection.textContent = "Receptor selecionado. Conferindo descritores HID...";
    window.X11HidTransport.checkDevice(device);
    connection.textContent = "Descritores compatíveis. Mova o mouse para gerar o evento passivo 03 55...";
    const result = await window.X11HidTransport.inspect(device);
    if (!result.identified) { connection.textContent = result.message; return; }
    const p=window.X11Protocol;
    const dpi=result.reports[0x04] && p.decodeDpiReport(result.reports[0x04]);
    const polling=result.reports[0x06] && p.decodePollingReport(result.reports[0x06]);
    const lighting=result.reports[0x05] && p.decodeLightingReport(result.reports[0x05]);
    const version=result.reports[0x0B];
    applyReadbackToControls({dpi, polling, lighting});
    const lines=[
      "Modelo identificado por evento passivo 03 55.",
      "Firmware: "+(version?Array.from(version.slice(1,4)).map(v=>v.toString(16).padStart(2,"0")).join(" "):"não lido"),
      "Polling: "+(polling?polling+" Hz":"não validado"),
      "DPI: "+(dpi?dpi.stages.join(" / ")+" · ativo "+dpi.activeStage:"não validado"),
      "Angle Snap: "+(dpi?(dpi.angleSnap?"ligado":"desligado"):"não lido"),
      "Ripple Control: "+(dpi?(dpi.rippleControl?"ligado":"desligado"):"não lido"),
      "Iluminação: "+(lighting?["Desligada","Fixa","Respiração","Neon","Ciclo de cores","DPI fixo","DPI respirando"][lighting.mode]:"não validada"),
      "RGB: "+(lighting?[lighting.red,lighting.green,lighting.blue].join(", "):"não lido"),
      "Brilho/velocidade/debounce: "+(lighting?lighting.brightness+"/8 · "+lighting.speed+"/8 · "+lighting.debounce+" ms":"não lido"),
      "Nenhuma configuração foi alterada."
    ];
    if(result.errors.length) lines.push("Avisos: "+result.errors.join(" | "));
    connection.textContent=lines.join("\n");
  } catch(error) {
    connection.textContent="Leitura interrompida com segurança: "+(error.message||error.name)+". Nenhuma configuração foi enviada.";
  } finally { connectButton.disabled=false; }
});

// Transporte WebHID experimental: abre o receptor e realiza somente leitura após evento passivo 03 55.
// Nenhum relatório de configuração é enviado nesta versão; gravação permanece bloqueada até testes físicos.

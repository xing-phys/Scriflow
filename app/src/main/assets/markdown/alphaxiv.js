// Render only the TeX expression. Surrounding paper text stays in native Android views.
window.equation = async function (tex, display, size, limit) {
  window.result = null;
  try {
    await MathJax.startup.promise;
    const node = await MathJax.tex2svgPromise(tex, {display});
    const svg = node.querySelector("svg");
    if (!svg || svg.querySelector('[data-mml-node="merror"]')) throw Error();
    const box = svg.viewBox.baseVal;
    const scale = Math.min(size / 1000, limit / box.width, 512 / box.height);
    const canvas = document.createElement("canvas");
    canvas.width = Math.ceil(box.width * scale);
    canvas.height = Math.ceil(box.height * scale);
    svg.setAttribute("width", canvas.width);
    svg.setAttribute("height", canvas.height);
    svg.style.color = "black";
    const image = new Image();
    await new Promise((resolve, reject) => {
      image.onload = resolve;
      image.onerror = reject;
      image.src = "data:image/svg+xml;charset=utf-8," + encodeURIComponent(new XMLSerializer().serializeToString(svg));
    });
    canvas.getContext("2d").drawImage(image, 0, 0);
    window.result = [Math.round(-box.y * scale), canvas.toDataURL().split(",")[1]];
  } catch (_) { window.result = []; }
};

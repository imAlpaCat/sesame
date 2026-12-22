// Draws app/src/main/assets/doorway.frag; build.py puts FRAG and LIGHT in front of this.
function createScene(cv){const gl=cv.getContext('webgl2',{antialias:false,preserveDrawingBuffer:true});if(!gl)return null;const sh=(t,s)=>{const x=gl.createShader(t);gl.shaderSource(x,s);gl.compileShader(x);if(!gl.getShaderParameter(x,gl.COMPILE_STATUS))throw Error(gl.getShaderInfoLog(x));return x};
  const p=gl.createProgram();gl.attachShader(p,sh(gl.VERTEX_SHADER,'#version 300 es\nvoid main(){vec2 p=vec2((gl_VertexID<<1)&2,gl_VertexID&2);gl_Position=vec4(p*2.-1.,0,1);}'));gl.attachShader(p,sh(gl.FRAGMENT_SHADER,FRAG));gl.linkProgram(p);gl.useProgram(p);const loc={};
  gl.enable(gl.BLEND);gl.blendFunc(gl.CONSTANT_ALPHA,gl.ONE_MINUS_CONSTANT_ALPHA);
  return(u,scale,i,alpha)=>{const w=Math.round(cv.clientWidth*scale),h=Math.round(cv.clientHeight*scale);const resized=cv.width!==w||cv.height!==h;if(resized){cv.width=w;cv.height=h}gl.viewport(0,0,w,h);
    for(const k in u){const l=loc[k]??=gl.getUniformLocation(p,k),v=u[k];Array.isArray(v)?gl.uniform3fv(l,v):gl.uniform1f(l,v)}
    gl.uniform2f(loc.r??=gl.getUniformLocation(p,'uRes'),w,h);gl.uniform1f(loc.j??=gl.getUniformLocation(p,'uJ'),(i*.618034)%1);gl.uniform1f(loc.q??=gl.getUniformLocation(p,'uQ'),alpha?0:1);gl.blendColor(0,0,0,resized?1:alpha||1/(i+1));gl.drawArrays(gl.TRIANGLES,0,3)}}
const HOURS=Object.fromEntries(Object.entries(LIGHT).map(([h,v])=>[h,Object.fromEntries(Object.entries(v).map(([k,a])=>[k,a.length===1?a[0]:a]))]));

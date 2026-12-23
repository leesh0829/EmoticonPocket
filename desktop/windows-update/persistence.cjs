
'use strict';
function persistenceBarrier(drain) {
  let closed = false, generation = 0; const active = new Set();
  return {
    run(action) {
      if (closed) return Promise.reject(Error('Update preparation is saving application data. Try again later.'));
      const work = Promise.resolve().then(action); active.add(work);
      work.then(() => active.delete(work), () => active.delete(work)); return work;
    },
    async prepare(signal) {
      const current = ++generation; closed = true;
      try { await Promise.all([...active]); signal?.throwIfAborted(); await drain(); signal?.throwIfAborted(); }
      catch (error) { if (current === generation) closed = false; throw error; }
    },
    reopen() { generation++; closed = false; },
  };
}
module.exports = { persistenceBarrier };

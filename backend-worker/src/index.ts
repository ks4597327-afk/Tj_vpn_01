import { handleWorkerRequest } from './app.js';
import { WorkerBindings } from './config/env.js';

export default {
  async fetch(request: Request, env: WorkerBindings, _ctx: ExecutionContext): Promise<Response> {
    return handleWorkerRequest(request, env);
  },
};

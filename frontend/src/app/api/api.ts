import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

const API_BASE = '/api/v1';

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  requisitar<T>(metodo: 'GET' | 'POST' | 'PUT' | 'DELETE', caminho: string, corpo?: unknown) {
    return firstValueFrom(
      this.http.request<T>(metodo, `${API_BASE}${caminho}`, {
        body: corpo,
        headers: { Accept: 'application/json, application/problem+json' },
        timeout: 15_000,
      }),
    );
  }
}

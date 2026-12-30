import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';

export const API_BASE = '/api/v1';
const opcoes = {
  headers: { Accept: 'application/json, application/problem+json' },
  timeout: 15_000,
};

@Injectable({ providedIn: 'root' })
export class Api {
  private readonly http = inject(HttpClient);

  requisitar<T>(metodo: 'GET' | 'POST' | 'PUT' | 'DELETE', caminho: string, corpo?: unknown) {
    return firstValueFrom(
      this.http.request<T>(metodo, `${API_BASE}${caminho}`, {
        ...opcoes,
        body: corpo,
      }),
    );
  }

  consultar<T>(caminho: string, params: Record<string, string | number>) {
    return firstValueFrom(
      this.http.get<T>(`${API_BASE}${caminho}`, { ...opcoes, params, observe: 'response' }),
    );
  }
}

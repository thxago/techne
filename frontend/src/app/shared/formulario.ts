import { AbstractControl, ValidatorFn, Validators } from '@angular/forms';
import { ProblemaApi } from '../api/problema-api';

export function textoObrigatorio(tamanho: number): ValidatorFn[] {
  return [Validators.required, Validators.pattern(/\S/), Validators.maxLength(tamanho)];
}

export function erroDoCampo(
  controle: AbstractControl,
  campo: string,
  problema: ProblemaApi | null = null,
): string | null {
  const erroServidor = problema?.campos.find((erro) => erro.field === campo);
  if (erroServidor) {
    return erroServidor.message;
  }
  if (!controle.touched || !controle.invalid) {
    return null;
  }
  if (controle.hasError('required') || controle.hasError('pattern')) {
    return 'Preencha este campo.';
  }
  if (controle.hasError('email')) {
    return 'Informe um e-mail válido.';
  }
  if (controle.hasError('inteiro') || controle.hasError('min') || controle.hasError('max')) {
    return 'Informe um número inteiro entre 1 e 2.147.483.647.';
  }
  return 'Confira o tamanho do valor informado.';
}

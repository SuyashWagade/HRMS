import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { zodResolver } from '@hookform/resolvers/zod';
import { useAuth } from '../auth/AuthContext';
import type { ApiError } from '../api/client';

const loginSchema = z.object({
  email: z.string().email('Enter a valid work email'),
  password: z.string().min(1, 'Password is required'),
});

type LoginForm = z.infer<typeof loginSchema>;

export function LoginPage() {
  const { login } = useAuth();
  const [serverError, setServerError] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<LoginForm>({ resolver: zodResolver(loginSchema) });

  const onSubmit = async (values: LoginForm) => {
    setServerError(null);
    try {
      await login(values.email, values.password);
    } catch (e) {
      const err = e as ApiError;
      setServerError(err.detail || 'Login failed');
    }
  };

  return (
    <div style={{ display: 'flex', minHeight: '100vh', alignItems: 'center', justifyContent: 'center' }}>
      <form onSubmit={handleSubmit(onSubmit)} className="card" style={{ width: '100%', maxWidth: 400 }}>
        <h2 style={{ marginTop: 0 }}>Enterprise HRMS</h2>
        <p style={{ color: 'var(--muted)', marginBottom: '1.25rem' }}>Sign in to Admin & HR Portal</p>

        <div style={{ marginBottom: '1rem' }}>
          <label htmlFor="email">Work Email</label>
          <input id="email" type="email" {...register('email')} autoComplete="email" />
          {errors.email && <div className="error-text">{errors.email.message}</div>}
        </div>

        <div style={{ marginBottom: '1rem' }}>
          <label htmlFor="password">Password</label>
          <input id="password" type="password" {...register('password')} autoComplete="current-password" />
          {errors.password && <div className="error-text">{errors.password.message}</div>}
        </div>

        {serverError && <div className="error-text" style={{ marginBottom: '1rem' }}>{serverError}</div>}

        <button className="btn" type="submit" disabled={isSubmitting} style={{ width: '100%' }}>
          {isSubmitting ? 'Signing in...' : 'Sign In'}
        </button>
      </form>
    </div>
  );
}


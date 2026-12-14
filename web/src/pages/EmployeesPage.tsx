import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { zodResolver } from '@hookform/resolvers/zod';
import { apiFetch, type ApiError } from '../api/client';
import { useAuth } from '../auth/AuthContext';

interface Employee {
  id: string;
  employeeCode: string;
  firstName: string;
  lastName: string;
  workEmail: string;
  phoneNumber: string;
  departmentId: string;
  designationId: string;
  branchId: string;
  employmentType: string;
  status: string;
  dateOfJoining: string;
}

interface PageResponse<T> {
  items: T[];
  page: number;
  totalItems: number;
  totalPages: number;
}

interface OrgItem {
  id: string;
  code: string;
  name: string;
}

const createEmpSchema = z.object({
  firstName: z.string().min(1, 'Required'),
  lastName: z.string().min(1, 'Required'),
  workEmail: z.string().email('Valid email required'),
  phoneNumber: z.string().min(8, 'Valid phone required'),
  branchId: z.string().uuid('Select branch'),
  departmentId: z.string().uuid('Select department'),
  designationId: z.string().uuid('Select designation'),
  employmentType: z.enum(['FULL_TIME', 'PART_TIME', 'CONTRACT', 'INTERN']),
  status: z.enum(['ACTIVE', 'PROBATION', 'CONFIRMED']),
  dateOfJoining: z.string().min(1, 'Required'),
  initialPassword: z.string().min(8, 'Min 8 chars').optional().or(z.literal('')),
});

type CreateEmpForm = z.infer<typeof createEmpSchema>;

export function EmployeesPage() {
  const { can } = useAuth();
  const qc = useQueryClient();
  const [showModal, setShowModal] = useState(false);
  const [formError, setFormError] = useState<string | null>(null);

  const employeesQuery = useQuery({
    queryKey: ['employees'],
    queryFn: () => apiFetch<PageResponse<Employee>>('/api/v1/employees?size=50'),
  });

  const branchesQuery = useQuery({
    queryKey: ['org-branches'],
    queryFn: () => apiFetch<OrgItem[]>('/api/v1/organization/branches'),
    enabled: showModal,
  });

  const deptsQuery = useQuery({
    queryKey: ['org-departments'],
    queryFn: () => apiFetch<OrgItem[]>('/api/v1/organization/departments'),
    enabled: showModal,
  });

  const desigsQuery = useQuery({
    queryKey: ['org-designations'],
    queryFn: () => apiFetch<OrgItem[]>('/api/v1/organization/designations'),
    enabled: showModal,
  });

  const {
    register,
    handleSubmit,
    reset,
    formState: { errors },
  } = useForm<CreateEmpForm>({
    resolver: zodResolver(createEmpSchema),
    defaultValues: {
      employmentType: 'FULL_TIME',
      status: 'PROBATION',
      dateOfJoining: new Date().toISOString().slice(0, 10),
    },
  });

  const createMutation = useMutation({
    mutationFn: (payload: CreateEmpForm) =>
      apiFetch<Employee>('/api/v1/employees', {
        method: 'POST',
        body: JSON.stringify({
          ...payload,
          initialPassword: payload.initialPassword || null,
        }),
      }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['employees'] });
      setShowModal(false);
      reset();
    },
    onError: (err: ApiError) => {
      setFormError(err.detail || 'Failed to create employee');
    },
  });

  return (
    <div>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '1rem' }}>
        <h2 style={{ margin: 0 }}>Employees</h2>
        {can('EMPLOYEE_CREATE') && (
          <button className="btn" onClick={() => { setFormError(null); setShowModal(true); }}>
            + Add Employee
          </button>
        )}
      </div>

      <div className="card">
        {employeesQuery.isLoading && <p>Loading employees...</p>}
        {employeesQuery.isError && (
          <p className="error-text">{(employeesQuery.error as unknown as ApiError)?.detail || 'Failed to load employees'}</p>
        )}
        {employeesQuery.data && employeesQuery.data.items.length === 0 && (
          <p style={{ color: 'var(--muted)' }}>No employees registered yet.</p>
        )}
        {employeesQuery.data && employeesQuery.data.items.length > 0 && (
          <table>
            <thead>
              <tr>
                <th>Code</th>
                <th>Name</th>
                <th>Work Email</th>
                <th>Phone</th>
                <th>Type</th>
                <th>Status</th>
                <th>Joined</th>
              </tr>
            </thead>
            <tbody>
              {employeesQuery.data.items.map((emp) => (
                <tr key={emp.id}>
                  <td>{emp.employeeCode}</td>
                  <td>{emp.firstName} {emp.lastName}</td>
                  <td>{emp.workEmail}</td>
                  <td>{emp.phoneNumber}</td>
                  <td>{emp.employmentType}</td>
                  <td><span className="badge">{emp.status}</span></td>
                  <td>{emp.dateOfJoining}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>

      {showModal && (
        <div className="modal-backdrop">
          <div className="modal-card">
            <h3 style={{ marginTop: 0 }}>Register Employee</h3>
            <form onSubmit={handleSubmit((v) => createMutation.mutate(v))}>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '0.75rem' }}>
                <div>
                  <label>First Name</label>
                  <input {...register('firstName')} />
                  {errors.firstName && <div className="error-text">{errors.firstName.message}</div>}
                </div>
                <div>
                  <label>Last Name</label>
                  <input {...register('lastName')} />
                  {errors.lastName && <div className="error-text">{errors.lastName.message}</div>}
                </div>
                <div>
                  <label>Work Email</label>
                  <input type="email" {...register('workEmail')} />
                  {errors.workEmail && <div className="error-text">{errors.workEmail.message}</div>}
                </div>
                <div>
                  <label>Phone Number</label>
                  <input {...register('phoneNumber')} />
                  {errors.phoneNumber && <div className="error-text">{errors.phoneNumber.message}</div>}
                </div>
                <div>
                  <label>Branch</label>
                  <select {...register('branchId')}>
                    <option value="">Select branch</option>
                    {branchesQuery.data?.map((b) => (
                      <option key={b.id} value={b.id}>{b.name}</option>
                    ))}
                  </select>
                  {errors.branchId && <div className="error-text">{errors.branchId.message}</div>}
                </div>
                <div>
                  <label>Department</label>
                  <select {...register('departmentId')}>
                    <option value="">Select department</option>
                    {deptsQuery.data?.map((d) => (
                      <option key={d.id} value={d.id}>{d.name}</option>
                    ))}
                  </select>
                  {errors.departmentId && <div className="error-text">{errors.departmentId.message}</div>}
                </div>
                <div>
                  <label>Designation</label>
                  <select {...register('designationId')}>
                    <option value="">Select designation</option>
                    {desigsQuery.data?.map((d) => (
                      <option key={d.id} value={d.id}>{d.name}</option>
                    ))}
                  </select>
                  {errors.designationId && <div className="error-text">{errors.designationId.message}</div>}
                </div>
                <div>
                  <label>Date of Joining</label>
                  <input type="date" {...register('dateOfJoining')} />
                </div>
                <div>
                  <label>Employment Type</label>
                  <select {...register('employmentType')}>
                    <option value="FULL_TIME">Full Time</option>
                    <option value="PART_TIME">Part Time</option>
                    <option value="CONTRACT">Contract</option>
                    <option value="INTERN">Intern</option>
                  </select>
                </div>
                <div>
                  <label>Initial Status</label>
                  <select {...register('status')}>
                    <option value="PROBATION">Probation</option>
                    <option value="CONFIRMED">Confirmed</option>
                    <option value="ACTIVE">Active</option>
                  </select>
                </div>
              </div>

              <div style={{ marginTop: '0.75rem' }}>
                <label>Initial Login Password (optional, creates user account)</label>
                <input type="password" {...register('initialPassword')} placeholder="Min 8 characters" />
                {errors.initialPassword && <div className="error-text">{errors.initialPassword.message}</div>}
              </div>

              {formError && <div className="error-text" style={{ marginTop: '0.75rem' }}>{formError}</div>}

              <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '0.5rem', marginTop: '1.25rem' }}>
                <button type="button" className="btn btn-secondary" onClick={() => setShowModal(false)}>
                  Cancel
                </button>
                <button type="submit" className="btn" disabled={createMutation.isPending}>
                  {createMutation.isPending ? 'Saving...' : 'Create Employee'}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}


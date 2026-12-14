import React, { useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, StyleSheet, Text, TextInput, View } from 'react-native';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { mobileApiFetch } from '../api/client';

interface ApprovalInstance {
  id: string;
  requestType: string;
  status: string;
  currentStepOrder: number;
  createdAt: string;
}

export function ApprovalsScreen() {
  const qc = useQueryClient();
  const [rejectComment, setRejectComment] = useState('');
  const [rejectTarget, setRejectTarget] = useState<string | null>(null);
  const [errorText, setErrorText] = useState<string | null>(null);

  const pendingQuery = useQuery({
    queryKey: ['mobile-approvals-pending'],
    queryFn: () => mobileApiFetch<{ items: ApprovalInstance[] }>('/api/v1/approvals/pending'),
  });

  const actMutation = useMutation({
    mutationFn: ({ id, action, comment }: { id: string; action: string; comment?: string }) =>
      mobileApiFetch(`/api/v1/approvals/${id}/act`, {
        method: 'POST',
        body: JSON.stringify({ action, comment }),
      }),
    onSuccess: () => {
      setErrorText(null);
      setRejectTarget(null);
      setRejectComment('');
      qc.invalidateQueries({ queryKey: ['mobile-approvals-pending'] });
    },
    onError: (err: Error) => setErrorText(err.message),
  });

  if (pendingQuery.isLoading) {
    return (
      <View style={styles.center}>
        <ActivityIndicator size="large" />
      </View>
    );
  }

  return (
    <View style={styles.container}>
      <Text style={styles.heading}>Pending Approvals</Text>
      {errorText && <Text style={styles.error}>{errorText}</Text>}

      <FlatList
        data={pendingQuery.data?.items ?? []}
        keyExtractor={(item) => item.id}
        ListEmptyComponent={<Text style={styles.empty}>No pending approvals.</Text>}
        renderItem={({ item }) => (
          <View style={styles.card}>
            <Text style={styles.type}>{item.requestType} (Step {item.currentStepOrder})</Text>
            <Text style={styles.meta}>Submitted: {new Date(item.createdAt).toLocaleString()}</Text>

            {rejectTarget === item.id ? (
              <View style={{ marginTop: 8 }}>
                <TextInput
                  style={styles.input}
                  placeholder="Rejection comment (required)"
                  value={rejectComment}
                  onChangeText={setRejectComment}
                />
                <View style={styles.row}>
                  <Pressable style={styles.cancelBtn} onPress={() => setRejectTarget(null)}>
                    <Text>Cancel</Text>
                  </Pressable>
                  <Pressable
                    style={styles.rejectBtn}
                    onPress={() => actMutation.mutate({ id: item.id, action: 'REJECTED', comment: rejectComment })}
                  >
                    <Text style={styles.btnText}>Confirm Reject</Text>
                  </Pressable>
                </View>
              </View>
            ) : (
              <View style={styles.row}>
                <Pressable
                  style={styles.approveBtn}
                  onPress={() => actMutation.mutate({ id: item.id, action: 'APPROVED' })}
                >
                  <Text style={styles.btnText}>Approve</Text>
                </Pressable>
                <Pressable style={styles.rejectBtn} onPress={() => setRejectTarget(item.id)}>
                  <Text style={styles.btnText}>Reject</Text>
                </Pressable>
              </View>
            )}
          </View>
        )}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16, backgroundColor: '#f5f7fb' },
  center: { flex: 1, justifyContent: 'center', alignItems: 'center' },
  heading: { fontSize: 22, fontWeight: '700', marginBottom: 12, color: '#111827' },
  card: { backgroundColor: '#fff', padding: 14, borderRadius: 8, marginBottom: 10, borderWidth: 1, borderColor: '#e5e7eb' },
  type: { fontSize: 16, fontWeight: '600', color: '#111827' },
  meta: { fontSize: 13, color: '#6b7280', marginTop: 4 },
  row: { flexDirection: 'row', gap: 8, marginTop: 10 },
  approveBtn: { flex: 1, backgroundColor: '#16a34a', paddingVertical: 10, borderRadius: 6, alignItems: 'center' },
  rejectBtn: { flex: 1, backgroundColor: '#dc2626', paddingVertical: 10, borderRadius: 6, alignItems: 'center' },
  cancelBtn: { flex: 1, backgroundColor: '#e5e7eb', paddingVertical: 10, borderRadius: 6, alignItems: 'center' },
  btnText: { color: '#fff', fontWeight: '600' },
  input: { borderWidth: 1, borderColor: '#d1d5db', borderRadius: 6, padding: 8, backgroundColor: '#fff' },
  empty: { color: '#6b7280', textAlign: 'center', marginTop: 24 },
  error: { color: '#dc2626', marginBottom: 8 },
});


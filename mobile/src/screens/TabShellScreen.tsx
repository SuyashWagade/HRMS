import React from 'react';
import { createBottomTabNavigator } from '@react-navigation/bottom-tabs';
import { ProfileScreen } from './ProfileScreen';
import { ApprovalsScreen } from './ApprovalsScreen';
import { HomeScreen } from './HomeScreen';
import { AttendanceScreen } from './AttendanceScreen';
import { LeaveScreen } from './LeaveScreen';
import { useAuthStore } from '../store/authStore';

const Tab = createBottomTabNavigator();

export function TabShellScreen() {
  const user = useAuthStore((s) => s.user);
  const isApprover = Boolean(
    user?.roles.some((r) => ['SUPER_ADMIN', 'HR_ADMIN', 'DEPT_MANAGER', 'TEAM_LEADER'].includes(r))
  );

  return (
    <Tab.Navigator>
      <Tab.Screen name="Home" component={HomeScreen} />
      <Tab.Screen name="Attendance" component={AttendanceScreen} />
      <Tab.Screen name="Leave" component={LeaveScreen} />
      {isApprover && (
        <Tab.Screen name="Approvals" component={ApprovalsScreen} />
      )}
      <Tab.Screen name="Profile" component={ProfileScreen} />
    </Tab.Navigator>
  );
}

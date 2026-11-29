package com.lollipopmedia.shipflow.inflow;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.lollipopmedia.shipflow.Order;

/**
 * Runs updateInflow against a JdbcTemplate that answers like the inflow
 * database shown in migration/inFlow_Changes-reverse.sql, where BASE_Inventory
 * holds one row for each product and location.
 *
 * @author polylane
 *
 */
public class InflowOrderDaoLocationStockTest {

	private static final int PROD_ID = 1058;

	@Test
	public void updateInflowReadsTheQuantityOfTheLocationItWrites() throws Exception {
		StubJdbcTemplate template = new StubJdbcTemplate();
		template.stockRows.add(new StockRow(100, "", 210));
		template.stockRows.add(new StockRow(1, "", 10));

		newDao(template).updateInflow(ordersOf(10));

		assertEquals("UPDATE BASE_Inventory SET Quantity = 200 WHERE LocationId = 100 AND Sublocation = '' AND ProdId = 1058",
				template.executedStartingWith("UPDATE BASE_Inventory SET"));
		assertEquals("UPDATE BASE_InventoryQuantityTotal SET QuantityOnHand = QuantityOnHand - 10 WHERE ProdId = 1058",
				template.executedStartingWith("UPDATE BASE_InventoryQuantityTotal SET"));
		assertEquals("UPDATE BASE_InventoryCost SET InventoryCount = InventoryCount - 10 WHERE ProdId = 1058",
				template.executedStartingWith("UPDATE BASE_InventoryCost SET"));
		assertStockReadNamesLocation100(template);
	}

	@Test
	public void updateInflowSkipsAProductWithNoStockAtTheWrittenLocation() throws Exception {
		StubJdbcTemplate template = new StubJdbcTemplate();
		template.stockRows.add(new StockRow(1, "", 10));

		newDao(template).updateInflow(ordersOf(1));

		assertNull(template.executedStartingWith("UPDATE BASE_Inventory SET"));
		assertNull(template.executedStartingWith("UPDATE BASE_InventoryQuantityTotal SET"));
		assertNull(template.executedStartingWith("UPDATE BASE_InventoryCost SET"));
		assertEquals(0, template.countExecutedStartingWith("INSERT INTO SO_SalesOrder_Line"));
		assertStockReadNamesLocation100(template);
	}

	private void assertStockReadNamesLocation100(StubJdbcTemplate template) {
		String query = template.executedStartingWith("Select quantity from base_inventory");
		assertTrue("no stock read statement was executed", query != null);
		assertTrue(query, query.contains("LocationId = 100"));
		assertTrue(query, query.contains("Sublocation = ''"));
	}

	private InflowOrderDao newDao(JdbcTemplate template) throws Exception {
		InflowOrderDao dao = new InflowOrderDao();
		Field field = InflowOrderDao.class.getDeclaredField("jdbcTemplate");
		field.setAccessible(true);
		field.set(dao, template);
		return dao;
	}

	private List<Order> ordersOf(int quantity) {
		Order order = new Order();
		order.setQuantity(quantity);
		order.setSku("BLUETOOTH HEADSET: BN708 BLACK");
		List<Order> orders = new ArrayList<Order>();
		orders.add(order);
		return orders;
	}

	private static class StockRow {

		private final int locationId;
		private final String sublocation;
		private final int quantity;

		private StockRow(int locationId, String sublocation, int quantity) {
			this.locationId = locationId;
			this.sublocation = sublocation;
			this.quantity = quantity;
		}
	}

	private static class StubJdbcTemplate extends JdbcTemplate {

		private final List<StockRow> stockRows = new ArrayList<StockRow>();
		private final List<String> executed = new ArrayList<String>();

		@Override
		public Map<String, Object> queryForMap(String sql) {
			Map<String, Object> salesOrder = new HashMap<String, Object>();
			salesOrder.put("SalesOrderId", Integer.valueOf(152));
			salesOrder.put("OrderNumber", "SO-000048");
			return salesOrder;
		}

		@Override
		public int queryForInt(String sql) {
			String lower = sql.toLowerCase();
			if (lower.contains("from base_product")) {
				return PROD_ID;
			}
			if (lower.contains("max(inventorylogbatchid)")) {
				return 299;
			}
			if (lower.contains("max(inventorycostlogbatchid)")) {
				return 3485;
			}
			if (lower.contains("max(so_salesordership_line)")) {
				return 112;
			}
			if (lower.contains("select quantity")) {
				executed.add(sql);
				return quantityOfStockRows(sql);
			}
			throw new IllegalStateException("unexpected query: " + sql);
		}

		@Override
		public Object queryForObject(String sql, Class requiredType) {
			return Double.valueOf(1.24);
		}

		@Override
		public void execute(String sql) {
			executed.add(sql);
		}

		@Override
		public int update(String sql) {
			executed.add(sql);
			return 1;
		}

		private int quantityOfStockRows(String sql) {
			String lower = sql.toLowerCase();
			boolean byLocation = lower.contains("locationid");
			boolean bySublocation = lower.contains("sublocation");
			List<Integer> matches = new ArrayList<Integer>();
			for (StockRow row : stockRows) {
				if (byLocation && row.locationId != 100) {
					continue;
				}
				if (bySublocation && !"".equals(row.sublocation)) {
					continue;
				}
				matches.add(Integer.valueOf(row.quantity));
			}
			if (matches.isEmpty()) {
				throw new EmptyResultDataAccessException(1);
			}
			if (matches.size() > 1) {
				throw new IncorrectResultSizeDataAccessException(1, matches.size());
			}
			return matches.get(0).intValue();
		}

		private String executedStartingWith(String prefix) {
			for (String sql : executed) {
				if (sql.startsWith(prefix)) {
					return sql;
				}
			}
			return null;
		}

		private int countExecutedStartingWith(String prefix) {
			int count = 0;
			for (String sql : executed) {
				if (sql.startsWith(prefix)) {
					count++;
				}
			}
			return count;
		}
	}
}
